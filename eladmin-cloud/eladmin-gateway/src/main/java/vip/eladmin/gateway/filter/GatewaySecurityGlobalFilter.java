package vip.eladmin.gateway.filter;

import io.jsonwebtoken.Claims;
import io.netty.util.NetUtil;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;
import vip.eladmin.common.config.properties.InternalAuthProperties;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.exception.ApiError;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.JsonUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.gateway.config.GatewayProperties;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;

/**
 * 网关全局安全过滤器：
 * 1. 剥离外部伪造的内部透传头并注入可信内部密钥与客户端真实 IP；
 * 2. 拦截外部直接访问内部 RPC 路径（/internal/）；
 * 3. 对非白名单请求完成 JWT 验签、Redis 在线会话摘要核验、会话自动续期并透传用户身份头。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GatewaySecurityGlobalFilter implements GlobalFilter, Ordered {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final GatewayProperties gatewayProperties;
    private final InternalAuthProperties internalAuthProperties;
    private final JwtTokenHelper jwtTokenHelper;
    private final ReactiveStringRedisTemplate reactiveRedisTemplate;

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // 放行 CORS 预检请求
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        // 严禁外部访问任何内部服务调用路径
        if (isInternalPath(path)) {
            return writeError(exchange.getResponse(), HttpStatus.FORBIDDEN, "禁止外部访问内部服务接口");
        }

        String clientIp = resolveClientIp(request);

        // 清洗外部伪造的内部头，并写入网关可信内部密钥与客户端 IP
        ServerHttpRequest sanitizedRequest = sanitizeHeaders(request, clientIp, null, null, null);

        if (isWhitelisted(path)) {
            return chain.filter(exchange.mutate().request(sanitizedRequest).build());
        }

        String rawHeader = request.getHeaders().getFirst(jwtTokenHelper.getProperties().getHeader());
        String token = jwtTokenHelper.extractBearerToken(rawHeader);
        if (StringUtils.isBlank(token)) {
            return writeError(exchange.getResponse(), HttpStatus.UNAUTHORIZED, "登录状态已过期，请重新登录");
        }

        Claims claims;
        String sessionId;
        Long userId;
        String username;
        try {
            claims = jwtTokenHelper.getClaims(token);
            username = claims.getSubject();
            userId = jwtTokenHelper.getUserId(claims);
            sessionId = jwtTokenHelper.getSessionId(claims);
        } catch (JwtException | IllegalArgumentException e) {
            return writeError(exchange.getResponse(), HttpStatus.UNAUTHORIZED, "无效的登录令牌");
        }
        if (StringUtils.isBlank(username) || userId == null) {
            return writeError(exchange.getResponse(), HttpStatus.UNAUTHORIZED, "无效的登录令牌");
        }

        String loginKey = jwtTokenHelper.sessionKey(sessionId);
        String expectedTokenHash = jwtTokenHelper.tokenHash(token);

        return reactiveRedisTemplate.opsForValue().get(loginKey)
                .defaultIfEmpty("")
                .flatMap(sessionJson -> {
                    if (StringUtils.isBlank(sessionJson)) {
                        return writeError(exchange.getResponse(), HttpStatus.UNAUTHORIZED, "登录状态已过期，请重新登录");
                    }
                    if (!matchesOnlineSession(sessionJson, expectedTokenHash)) {
                        return writeError(exchange.getResponse(), HttpStatus.UNAUTHORIZED, "登录会话已失效，请重新登录");
                    }
                    ServerHttpRequest mutated = sanitizeHeaders(request, clientIp, userId, username, sessionId);
                    return Mono.when(renewIfNecessary(loginKey),
                            chain.filter(exchange.mutate().request(mutated).build()));
                });
    }

    boolean matchesOnlineSession(String sessionJson, String expectedTokenHash) {
        if (StringUtils.isBlank(sessionJson)) {
            return false;
        }
        try {
            JsonNode root = JsonUtils.readTree(sessionJson);
            JsonNode payload = root;
            if (root != null && root.isArray() && root.size() >= 2) {
                payload = root.get(1);
            }
            JsonNode hashNode = payload == null ? null : payload.get("tokenHash");
            if (hashNode == null || !hashNode.isString()) {
                return false;
            }
            String savedHash = hashNode.asString();
            return MessageDigest.isEqual(
                    savedHash.getBytes(StandardCharsets.US_ASCII),
                    expectedTokenHash.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) {
            log.warn("解析 Redis 在线会话 JSON 失败: {}", e.getMessage());
            return false;
        }
    }

    private Mono<Boolean> renewIfNecessary(String loginKey) {
        Long detect = jwtTokenHelper.getProperties().getDetect();
        Long renew = jwtTokenHelper.getProperties().getRenew();
        if (detect == null || renew == null || detect <= 0 || renew <= 0) {
            return Mono.just(false);
        }
        return reactiveRedisTemplate.getExpire(loginKey)
                .flatMap(ttl -> {
                    if (ttl != null && !ttl.isNegative() && ttl.toMillis() <= detect) {
                        return reactiveRedisTemplate.expire(loginKey, Duration.ofMillis(ttl.toMillis() + renew));
                    }
                    return Mono.just(false);
                })
                .onErrorResume(ex -> {
                    log.debug("自动续期在线会话失败: {}", ex.getMessage());
                    return Mono.just(false);
                });
    }

    ServerHttpRequest sanitizeHeaders(ServerHttpRequest request, String clientIp,
                                      Long userId, String username, String sessionId) {
        return request.mutate().headers(headers -> {
            headers.remove(SecurityConstants.HEADER_USER_ID);
            headers.remove(SecurityConstants.HEADER_USERNAME);
            headers.remove(SecurityConstants.HEADER_USERNAME_ENCODED);
            headers.remove(SecurityConstants.HEADER_SESSION_ID);
            headers.remove(SecurityConstants.HEADER_CLIENT_IP);
            headers.remove(SecurityConstants.HEADER_INTERNAL_TOKEN);
            headers.set(SecurityConstants.HEADER_INTERNAL_TOKEN, internalAuthProperties.getInternalSecret());
            if (StringUtils.isNotBlank(clientIp)) {
                headers.set(SecurityConstants.HEADER_CLIENT_IP, clientIp);
            }
            if (userId != null && StringUtils.isNotBlank(username)) {
                headers.set(SecurityConstants.HEADER_USER_ID, String.valueOf(userId));
                if (username.chars().allMatch(c -> c >= 0x21 && c <= 0x7e)) {
                    headers.set(SecurityConstants.HEADER_USERNAME, username);
                } else {
                    headers.set(SecurityConstants.HEADER_USERNAME_ENCODED,
                            Base64.getUrlEncoder().withoutPadding().encodeToString(username.getBytes(StandardCharsets.UTF_8)));
                }
            }
            if (StringUtils.isNotBlank(sessionId)) {
                headers.set(SecurityConstants.HEADER_SESSION_ID, sessionId);
            }
        }).build();
    }

    private boolean isWhitelisted(String path) {
        if (gatewayProperties.getWhitelist() == null) {
            return false;
        }
        for (String pattern : gatewayProperties.getWhitelist()) {
            if (PATH_MATCHER.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    private boolean isInternalPath(String path) {
        if (path == null) {
            return false;
        }
        return path.contains("/internal/") || path.endsWith("/internal");
    }

    String resolveClientIp(ServerHttpRequest request) {
        InetSocketAddress peer = request.getRemoteAddress();
        if (peer == null || peer.getAddress() == null) {
            return "unknown";
        }
        String remoteIp = peer.getAddress().getHostAddress();
        if (!gatewayProperties.isTrustForwardHeaders() || gatewayProperties.getTrustedProxies().stream()
                .map(NetUtil::createInetAddressFromIpAddressString).noneMatch(peer.getAddress()::equals)) {
            return remoteIp;
        }
        // 前置代理须覆盖来源头。只接受单个合法地址，避免误用客户端提供的转发链。
        String ip = request.getHeaders().getFirst("X-Real-IP");
        if (StringUtils.isBlank(ip)) {
            ip = request.getHeaders().getFirst("X-Forwarded-For");
        }
        InetAddress address = ip == null ? null : NetUtil.createInetAddressFromIpAddressString(ip.trim());
        return address == null ? remoteIp : address.getHostAddress();
    }

    private Mono<Void> writeError(ServerHttpResponse response, HttpStatus status, String message) {
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = JsonUtils.toJson(ApiError.error(status.value(), message)).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
