package vip.eladmin.auth.service;

import cn.hutool.core.util.IdUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import vip.eladmin.api.system.client.SystemInternalClient;
import vip.eladmin.api.system.dto.AuthUserDetailDto;
import vip.eladmin.common.config.RedisConfiguration;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.LoginLogEvent;
import vip.eladmin.common.model.OnlineSession;
import vip.eladmin.common.model.OnlineUserDto;
import vip.eladmin.common.model.WebSocketEvent;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.JsonUtils;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * 认证中心会话管理服务：负责在线会话写入/注销、单点登录踢人、WS 一次性凭据签发与异步登录日志上报
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthSessionService {

    private static final String WS_TICKET_PREFIX = "websocket::ticket:";

    private static final RedisSerializer<Object> SESSION_SERIALIZER = RedisConfiguration.createJsonRedisSerializer();

    // 前三个键依次为账号索引、新会话和授权版本，成功后才删除本来源失败计数、锁定键和旧会话。
    private static final DefaultRedisScript<Long> SAVE_SESSION = new DefaultRedisScript<>("""
            if (redis.call('GET', KEYS[3]) or '0') ~= ARGV[6] then
                return -1
            end
            if ARGV[1] == 'single' and (redis.call('GET', KEYS[1]) or '') ~= ARGV[2] then
                return 0
            end
            redis.call('SET', KEYS[2], ARGV[3], 'PX', ARGV[4])
            redis.call('SET', KEYS[1], ARGV[5], 'PX', ARGV[4])
            for i = 4, #KEYS do
                redis.call('DEL', KEYS[i])
            end
            return 1
            """, Long.class);

    private final JwtTokenHelper jwtTokenHelper;
    private final RedisUtils redisUtils;
    private final StringRedisTemplate stringRedisTemplate;
    private final SystemInternalClient systemInternalClient;

    /**
     * 写入共享在线会话到 Redis
     */
    public void saveSession(AuthUserDetailDto user, String token, HttpServletRequest request, boolean singleLogin) {
        String ip = StringUtils.getIp(request);
        String sessionId = jwtTokenHelper.getSessionId(token);
        String browser = StringUtils.getBrowser(request);
        String address = StringUtils.getCityInfo(ip);
        OnlineUserDto onlineUser = new OnlineUserDto(
                sessionId,
                user.getUsername(),
                user.getNickName(),
                user.getDeptName() == null ? "" : user.getDeptName(),
                browser,
                ip,
                address,
                new Date()
        );
        OnlineSession session = new OnlineSession(onlineUser, jwtTokenHelper.tokenHash(token), user.getId());
        storeSession(session, singleLogin, user.getAuthorizationRevision(), StringUtils.getRemoteIp(request));
    }

    void storeSession(OnlineSession session, boolean singleLogin, long revision, String sourceIp) {
        long validityMs = jwtTokenHelper.getProperties().getTokenValidityInSeconds();
        String sessionId = session.getUser().getSessionId();
        String newKey = jwtTokenHelper.sessionKey(sessionId);
        String index = "online_index:" + jwtTokenHelper.getProperties().getOnlineKey() + session.getUserId();
        String payload = new String(SESSION_SERIALIZER.serialize(session), StandardCharsets.UTF_8);
        String username = session.getUser().getUserName();
        String prefix = jwtTokenHelper.sessionKeyPrefix(username);
        for (int attempt = 0; attempt < 3; attempt++) {
            List<String> keys = new ArrayList<>();
            keys.add(index);
            keys.add(newKey);
            keys.add(CacheKey.ROLE_AUTH_REVISION + session.getUserId());
            keys.add(AuthLoginSecurityService.sourceFailKey(username, sourceIp));
            keys.add(AuthLoginSecurityService.sourceLockKey(username, sourceIp));
            String previous = singleLogin ? stringRedisTemplate.opsForValue().get(index) : null;
            List<String> oldSessions = singleLogin ? previousSessions(prefix, previous, newKey) : Collections.emptyList();
            keys.addAll(oldSessions);
            Long saved = stringRedisTemplate.execute(SAVE_SESSION, keys,
                    singleLogin ? "single" : "multi", previous == null ? "" : previous,
                    payload, Long.toString(validityMs), singleLogin ? newKey : "multi:" + sessionId, Long.toString(revision));
            // 只有在线索引竞争可以重试。凭据快照过期必须重新验密，不能用新版本重试。
            if (Long.valueOf(-1).equals(saved)) {
                throw new BadRequestException("账号信息已变更，请重新登录");
            }
            if (Long.valueOf(1).equals(saved)) {
                for (String key : oldSessions) {
                    publishCloseWebSocket(key.substring(jwtTokenHelper.sessionKeyPrefix().length()));
                }
                return;
            }
        }
        throw new BadRequestException(HttpStatus.SERVICE_UNAVAILABLE, "登录请求过于频繁，请稍后重试");
    }

    private List<String> previousSessions(String prefix, String previous, String newKey) {
        if (previous != null && previous.startsWith(prefix)) {
            return previous.equals(newKey) ? Collections.emptyList() : Collections.singletonList(previous);
        }
        // 升级前的会话、多端转单端，或会话续期后索引先过期时，按用户名查回旧键。
        List<String> keys = new ArrayList<>();
        ScanOptions options = ScanOptions.scanOptions().match(prefix + "*").count(512).build();
        try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
            cursor.forEachRemaining(key -> {
                if (key.startsWith(prefix) && !key.equals(newKey)) {
                    keys.add(key);
                }
            });
        }
        return keys;
    }

    /** 注销指定 Token 对应的在线会话，并广播关闭关联 WebSocket 连接。 */
    public void logout(String token) {
        String loginKey = jwtTokenHelper.loginKey(token);
        if (loginKey != null && matchesToken(loginKey, token)) {
            String sessionId = jwtTokenHelper.getSessionId(token);
            redisUtils.del(loginKey);
            publishCloseWebSocket(sessionId);
        }
    }

    /**
     * 签发绑定当前在线会话的 WebSocket 一次性握手凭据（30 秒有效）
     */
    public String issueWebSocketTicket(String token, String channel) {
        if (channel == null || !channel.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new BadRequestException("无效的 WebSocket 通道");
        }
        String loginKey = jwtTokenHelper.loginKey(token);
        if (loginKey == null || !matchesToken(loginKey, token)) {
            throw new BadRequestException(HttpStatus.UNAUTHORIZED, "登录会话已失效");
        }
        OnlineSession session = redisUtils.get(loginKey, OnlineSession.class);
        if (session == null || session.getUserId() == null) {
            throw new BadRequestException(HttpStatus.UNAUTHORIZED, "登录会话已失效");
        }
        String sessionId = jwtTokenHelper.getSessionId(token);
        String ticket = IdUtil.simpleUUID();
        stringRedisTemplate.opsForValue().set(
                WS_TICKET_PREFIX + ticket,
                channel + "|" + sessionId + "|" + session.getUserId(),
                Duration.ofSeconds(30)
        );
        return ticket;
    }

    /**
     * 异步向 eladmin-system 上报登录审计日志
     */
    @Async
    public void reportLoginLog(LoginLogEvent event) {
        if (event == null) {
            return;
        }
        try {
            systemInternalClient.saveLoginLog(event);
        } catch (Exception e) {
            log.warn("异步上报登录日志失败，username={}: {}", event.getUsername(), e.getMessage());
        }
    }

    private boolean matchesToken(String loginKey, String token) {
        OnlineSession session = redisUtils.get(loginKey, OnlineSession.class);
        String savedHash = session == null ? null : session.getTokenHash();
        if (savedHash == null) {
            return false;
        }
        return MessageDigest.isEqual(
                savedHash.getBytes(StandardCharsets.US_ASCII),
                jwtTokenHelper.tokenHash(token).getBytes(StandardCharsets.US_ASCII));
    }

    private void publishCloseWebSocket(String sessionId) {
        try {
            stringRedisTemplate.convertAndSend(
                    SecurityConstants.WS_EVENT_CHANNEL,
                    JsonUtils.toJson(WebSocketEvent.closeSession(sessionId)));
        } catch (Exception e) {
            log.warn("广播关闭 WebSocket 会话失败，sessionId={}: {}", sessionId, e.getMessage());
        }
    }
}
