package vip.eladmin.common.utils;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.config.properties.JwtProperties;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.LoginUser;

/**
 * 获取当前已认证登录用户上下文（完全基于 SecurityContextHolder 中的 LoginUser，解耦本地 UserDetailsService）
 */
@Slf4j
public class SecurityUtils {

    private SecurityUtils() {
    }

    /**
     * 获取当前登录用户上下文
     */
    public static LoginUser getLoginUser() {
        Authentication authentication = getAuthenticatedContext();
        Object principal = authentication.getPrincipal();
        if (principal instanceof LoginUser loginUser) {
            return loginUser;
        }
        UserApi userApi = SpringBeanHolder.getBean(UserApi.class);
        LoginUser loginUser = userApi.getByUsername(getCurrentUsername());
        if (loginUser == null) {
            throw new BadRequestException(HttpStatus.UNAUTHORIZED, "当前登录状态过期");
        }
        return loginUser;
    }

    /**
     * 获取当前登录用户的所属部门 ID
     */
    public static Long getCurrentDeptId() {
        return getLoginUser().getDeptId();
    }

    /**
     * 判断当前登录用户是否为超级管理员
     */
    public static boolean isAdmin() {
        return Boolean.TRUE.equals(getLoginUser().getIsAdmin());
    }

    /**
     * 获取当前用户 ID
     */
    public static Long getCurrentUserId() {
        LoginUser loginUser = getLoginUser();
        if (loginUser.getUserId() == null) {
            throw new BadRequestException(HttpStatus.UNAUTHORIZED, "当前登录状态过期");
        }
        return loginUser.getUserId();
    }

    /**
     * 获取当前用户名
     */
    public static String getCurrentUsername() {
        Authentication authentication = getAuthenticatedContext();
        Object principal = authentication.getPrincipal();
        if (principal instanceof LoginUser loginUser && StringUtils.isNotBlank(loginUser.getUsername())) {
            return loginUser.getUsername();
        }
        return authentication.getName();
    }

    /**
     * 获取当前请求携带的裸 JWT 令牌（优先从已认证上下文获取，其次从当前请求头提取）
     */
    public static String getToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)
                && authentication.getCredentials() instanceof String token
                && StringUtils.isNotBlank(token)) {
            return token;
        }
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        JwtProperties jwtProperties = SpringBeanHolder.getBean(JwtProperties.class);
        String bearerToken = request.getHeader(jwtProperties.getHeader());
        String prefix = jwtProperties.getTokenPrefix();
        if (StringUtils.isNotBlank(bearerToken) && bearerToken.startsWith(prefix)) {
            return bearerToken.substring(prefix.length()).trim();
        }
        return null;
    }

    private static Authentication getAuthenticatedContext() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new BadRequestException(HttpStatus.UNAUTHORIZED, "当前登录状态过期");
        }
        return authentication;
    }
}
