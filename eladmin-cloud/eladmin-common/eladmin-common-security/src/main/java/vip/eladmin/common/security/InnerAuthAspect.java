package vip.eladmin.common.security;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import vip.eladmin.common.annotation.InnerAuth;
import vip.eladmin.common.config.properties.InternalAuthProperties;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.utils.RequestHolder;

/**
 * 内部服务调用鉴权切面：拦截标注 {@link InnerAuth} 的接口，校验内部密钥头防外部绕过
 */
@Aspect
@RequiredArgsConstructor
public class InnerAuthAspect {

    private final InternalAuthProperties internalAuthProperties;

    @Before("@annotation(innerAuth)")
    public void checkMethod(InnerAuth innerAuth) {
        verify(innerAuth);
    }

    @Before("@within(innerAuth) && !@annotation(vip.eladmin.common.annotation.InnerAuth)")
    public void checkClass(InnerAuth innerAuth) {
        verify(innerAuth);
    }

    private void verify(InnerAuth innerAuth) {
        HttpServletRequest request;
        try {
            request = RequestHolder.getHttpServletRequest();
        } catch (Exception e) {
            throw new BadRequestException(HttpStatus.FORBIDDEN, "非法的内部服务请求上下文");
        }
        String internalToken = request.getHeader(SecurityConstants.HEADER_INTERNAL_TOKEN);
        if (!internalAuthProperties.matchesSecret(internalToken)) {
            throw new BadRequestException(HttpStatus.FORBIDDEN, "禁止外部直接访问内部服务接口");
        }
        if (innerAuth.requireUser()) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
                throw new BadRequestException(HttpStatus.UNAUTHORIZED, "内部调用缺少已认证用户上下文");
            }
        }
    }
}
