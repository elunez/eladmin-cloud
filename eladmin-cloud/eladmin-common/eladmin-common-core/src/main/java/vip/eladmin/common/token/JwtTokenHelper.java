package vip.eladmin.common.token;

import cn.hutool.core.util.IdUtil;
import cn.hutool.crypto.digest.DigestUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.AbstractDeserializer;
import io.jsonwebtoken.io.AbstractSerializer;
import io.jsonwebtoken.io.Deserializer;
import io.jsonwebtoken.io.Serializer;
import io.jsonwebtoken.security.Keys;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;
import vip.eladmin.common.config.properties.JwtProperties;
import vip.eladmin.common.exception.BadRequestException;
import javax.crypto.SecretKey;
import java.io.OutputStream;
import java.io.Reader;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 无状态 JWT 签发、验签与会话键派生核心工具（基于 JJWT + Jackson 3，Gateway / Auth / 资源服务共享）
 */
public class JwtTokenHelper {

    public static final String AUTHORITIES_UID_KEY = "userId";
    private static final Pattern SESSION_ID = Pattern.compile("[0-9a-f]{16}:[0-9a-f]{32}");

    private static final JsonMapper JWT_JSON_MAPPER = JsonMapper.builder().build();
    private static final Serializer<Map<String, ?>> JSON_SERIALIZER = new AbstractSerializer<>() {
        @Override
        protected void doSerialize(Map<String, ?> map, OutputStream out) {
            JWT_JSON_MAPPER.writeValue(out, map);
        }
    };
    private static final Deserializer<Map<String, ?>> JSON_DESERIALIZER = new AbstractDeserializer<>() {
        @Override
        @SuppressWarnings("unchecked")
        protected Map<String, ?> doDeserialize(Reader reader) {
            return JWT_JSON_MAPPER.readValue(reader, Map.class);
        }
    };

    private final JwtProperties properties;
    private volatile SecretKey signingKey;
    private volatile JwtParser jwtParser;

    public JwtTokenHelper(JwtProperties properties) {
        this.properties = properties;
        initIfConfigured();
    }

    private void initIfConfigured() {
        String secret = properties.getBase64Secret();
        if (!StringUtils.hasText(secret)) {
            return;
        }
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("JWT_BASE64_SECRET 必须是有效的 Base64 编码", e);
        }
        if (keyBytes.length < 64) {
            throw new IllegalStateException("JWT_BASE64_SECRET 解码后的长度必须至少为 64 字节（HS512 算法要求）");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.jwtParser = Jwts.parser()
                .json(JSON_DESERIALIZER)
                .verifyWith(signingKey)
                .build();
    }

    private void ensureInitialized() {
        if (this.signingKey == null || this.jwtParser == null) {
            synchronized (this) {
                if (this.signingKey == null || this.jwtParser == null) {
                    initIfConfigured();
                    if (this.signingKey == null) {
                        throw new IllegalStateException("请配置 jwt.base64-secret（至少 64 字节随机密钥的 Base64 编码）");
                    }
                }
            }
        }
    }

    /**
     * 签发 JWT 令牌（过期与续期由 Redis 在线会话统一控制）
     */
    public String createToken(Long userId, String username) {
        ensureInitialized();
        Map<String, Object> claims = new HashMap<>(4);
        claims.put(AUTHORITIES_UID_KEY, userId);
        return Jwts.builder()
                .json(JSON_SERIALIZER)
                .claims(claims)
                .id(IdUtil.simpleUUID())
                .subject(username)
                .signWith(signingKey, Jwts.SIG.HS512)
                .compact();
    }

    /**
     * 验签并解析 Claims
     */
    public Claims getClaims(String token) {
        ensureInitialized();
        return jwtParser.parseSignedClaims(token).getPayload();
    }

    /**
     * 从 Claims 中安全解析用户 ID
     */
    public Long getUserId(Claims claims) {
        if (claims == null) {
            return null;
        }
        Object uidObj = claims.get(AUTHORITIES_UID_KEY);
        if (uidObj instanceof Number) {
            return ((Number) uidObj).longValue();
        }
        if (uidObj instanceof String str && StringUtils.hasText(str)) {
            try {
                return Long.valueOf(str.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * 从 Authorization 头值中剥离令牌前缀，提取裸 JWT
     */
    public String extractBearerToken(String authorizationHeader) {
        String prefix = properties.getTokenPrefix();
        if (authorizationHeader != null && authorizationHeader.startsWith(prefix)) {
            return authorizationHeader.substring(prefix.length()).trim();
        }
        return null;
    }

    /**
     * 从合法 Token 派生会话唯一标识（sha256(username) 前 16 位:jti）
     */
    public String getSessionId(String token) {
        return getSessionId(getClaims(token));
    }

    /**
     * 从已解析 Claims 派生会话唯一标识
     */
    public String getSessionId(Claims claims) {
        String username = claims == null ? null : claims.getSubject();
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("会话缺少用户名");
        }
        String sessionId = userSessionSegment(username) + claims.getId();
        if (!SESSION_ID.matcher(sessionId).matches()) {
            throw new IllegalArgumentException("无效的会话标识");
        }
        return sessionId;
    }

    /**
     * 计算 Token 对应的完整 Redis 在线会话键
     */
    public String loginKey(String token) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        try {
            return sessionKeyPrefix() + getSessionId(token);
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 校验会话标识格式并拼装完整 Redis 会话键
     */
    public String sessionKey(String sessionId) {
        if (sessionId == null || !SESSION_ID.matcher(sessionId).matches()) {
            throw new BadRequestException("无效的会话标识");
        }
        return sessionKeyPrefix() + sessionId;
    }

    /**
     * 全局在线会话 Redis 键空间前缀
     */
    public String sessionKeyPrefix() {
        return "online_session:v2:" + properties.getOnlineKey();
    }

    /**
     * 指定用户的在线会话 Redis 键前缀
     */
    public String sessionKeyPrefix(String username) {
        return sessionKeyPrefix() + userSessionSegment(username);
    }

    /**
     * 计算令牌 SHA-256 摘要
     */
    public String tokenHash(String token) {
        return DigestUtil.sha256Hex(token);
    }

    public JwtProperties getProperties() {
        return properties;
    }

    private String userSessionSegment(String username) {
        return DigestUtil.sha256Hex(username).substring(0, 16) + ":";
    }
}
