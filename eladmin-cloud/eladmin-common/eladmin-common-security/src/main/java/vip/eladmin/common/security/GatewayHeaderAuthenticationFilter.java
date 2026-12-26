package vip.eladmin.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.config.properties.InternalAuthProperties;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.model.OnlineSession;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 资源微服务认证过滤器：
 * 1. 优先信任经网关校验密钥后透传的用户头（X-User-Id / X-Username / X-Internal-Token），从共享 Redis 加载 LoginUser；
 * 2. 支持内部服务调用（携带合法 X-Internal-Token 访问内部接口）；
 * 3. 当 allow-direct-token=true 时，兼容本地开发直连单服务携带 Bearer Token 调试。
 */
@Slf4j
@RequiredArgsConstructor
public class GatewayHeaderAuthenticationFilter extends OncePerRequestFilter {

    private static final String INTERNAL_SERVICE_AUTHORITY = "INTERNAL_SERVICE";

    private final InternalAuthProperties internalAuthProperties;
    private final JwtTokenHelper jwtTokenHelper;
    private final RedisUtils redisUtils;
    private final UserContextCache userContextCache;
    private final ObjectProvider<UserApi> userApiProvider;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            String internalToken = request.getHeader(SecurityConstants.HEADER_INTERNAL_TOKEN);
            boolean trustedInternal = internalAuthProperties.matchesSecret(internalToken);
            String bearerToken = jwtTokenHelper.extractBearerToken(
                    request.getHeader(jwtTokenHelper.getProperties().getHeader()));

            if (trustedInternal) {
                String encoded = request.getHeader(SecurityConstants.HEADER_USERNAME_ENCODED);
                String headerUsername = encoded == null ? request.getHeader(SecurityConstants.HEADER_USERNAME)
                        : new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
                String headerUserId = request.getHeader(SecurityConstants.HEADER_USER_ID);
                if (StringUtils.isNotBlank(headerUsername) && StringUtils.isNotBlank(headerUserId)) {
                    Long expectedUserId = parseLongSafely(headerUserId);
                    if (expectedUserId != null) {
                        LoginUser loginUser = resolveAndVerifyLoginUser(headerUsername, expectedUserId);
                        if (loginUser != null) {
                            setUserAuthentication(loginUser, bearerToken);
                        }
                    }
                } else if (isInternalEndpoint(request.getRequestURI())) {
                    // 纯服务间内部调用（如 auth 登录查用户、quartz 写日志/发告警）
                    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                            "internal-service", null,
                            Collections.singletonList(new SimpleGrantedAuthority(INTERNAL_SERVICE_AUTHORITY)));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } else if (internalAuthProperties.isAllowDirectToken() && StringUtils.isNotBlank(bearerToken)) {
                authenticateDirectToken(bearerToken);
            }
        } catch (Exception e) {
            log.debug("解析微服务认证上下文失败: {}", e.getMessage());
            SecurityContextHolder.clearContext();
        }
        filterChain.doFilter(request, response);
    }

    private void authenticateDirectToken(String token) {
        String loginKey = jwtTokenHelper.loginKey(token);
        if (loginKey == null) {
            return;
        }
        OnlineSession session = redisUtils.get(loginKey, OnlineSession.class);
        if (session == null || session.getTokenHash() == null) {
            return;
        }
        String actualHash = jwtTokenHelper.tokenHash(token);
        if (!MessageDigest.isEqual(
                session.getTokenHash().getBytes(StandardCharsets.US_ASCII),
                actualHash.getBytes(StandardCharsets.US_ASCII))) {
            return;
        }
        Claims claims;
        try {
            claims = jwtTokenHelper.getClaims(token);
        } catch (JwtException | IllegalArgumentException e) {
            return;
        }
        String username = claims.getSubject();
        Long tokenUserId = jwtTokenHelper.getUserId(claims);
        if (StringUtils.isBlank(username) || tokenUserId == null) {
            return;
        }
        LoginUser loginUser = resolveAndVerifyLoginUser(username, tokenUserId);
        if (loginUser == null) {
            redisUtils.del(loginKey);
            return;
        }
        checkRenewal(loginKey);
        setUserAuthentication(loginUser, token);
    }

    private LoginUser resolveAndVerifyLoginUser(String username, Long expectedUserId) {
        LoginUser loginUser = userContextCache.get(username);
        if (loginUser == null) {
            UserApi userApi = userApiProvider.getIfAvailable();
            if (userApi != null) {
                try {
                    loginUser = userApi.getByUsername(username);
                } catch (Exception e) {
                    log.warn("回源加载登录用户上下文失败，username={}: {}", username, e.getMessage());
                    return null;
                }
                if (loginUser != null) {
                    userContextCache.put(loginUser.getUsername(), loginUser);
                }
            }
        }
        if (loginUser == null || !Boolean.TRUE.equals(loginUser.getEnabled())
                || !expectedUserId.equals(loginUser.getUserId())) {
            return null;
        }
        return loginUser;
    }

    private void setUserAuthentication(LoginUser loginUser, String rawToken) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (Boolean.TRUE.equals(loginUser.getIsAdmin())) {
            authorities.add(new SimpleGrantedAuthority(ElConstant.SUPER_ADMIN_AUTHORITY));
        }
        for (String role : loginUser.getRoles()) {
            if (StringUtils.isNotBlank(role)) {
                String normalized = role.startsWith(ElConstant.ROLE_PREFIX) ? role : ElConstant.ROLE_PREFIX + role;
                authorities.add(new SimpleGrantedAuthority(normalized));
            }
        }
        for (String permission : loginUser.getPermissions()) {
            if (StringUtils.isNotBlank(permission)) {
                authorities.add(new SimpleGrantedAuthority(permission));
            }
        }
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(loginUser, rawToken, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private void checkRenewal(String loginKey) {
        long ttl = redisUtils.getExpire(loginKey);
        Long detect = jwtTokenHelper.getProperties().getDetect();
        Long renew = jwtTokenHelper.getProperties().getRenew();
        if (ttl >= 0 && detect != null && renew != null && ttl * 1000L <= detect) {
            redisUtils.expire(loginKey, ttl * 1000L + renew, TimeUnit.MILLISECONDS);
        }
    }

    private boolean isInternalEndpoint(String uri) {
        return uri != null && uri.contains("/internal/");
    }

    private Long parseLongSafely(String raw) {
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
