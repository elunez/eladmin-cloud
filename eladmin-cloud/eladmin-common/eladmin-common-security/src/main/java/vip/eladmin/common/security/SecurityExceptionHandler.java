package vip.eladmin.common.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vip.eladmin.common.exception.ApiError;
import static org.springframework.http.HttpStatus.FORBIDDEN;

/**
 * Spring Security 专项异常处理器（高于通用 GlobalExceptionHandler 优先级）
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class SecurityExceptionHandler {

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDeniedException(AccessDeniedException e) {
        log.warn("权限不足: {}", e.getMessage());
        ApiError error = ApiError.error(FORBIDDEN.value(), "无访问权限");
        return new ResponseEntity<>(error, FORBIDDEN);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiError> handleBadCredentialsException(BadCredentialsException e) {
        String rawMessage = e.getMessage();
        String message = ("坏的凭证".equals(rawMessage)
                || "Bad credentials".equalsIgnoreCase(rawMessage)
                || rawMessage == null)
                ? "用户名或密码不正确" : rawMessage;
        log.warn(message);
        ApiError error = ApiError.error(message);
        return new ResponseEntity<>(error, HttpStatus.valueOf(error.getStatus()));
    }
}
