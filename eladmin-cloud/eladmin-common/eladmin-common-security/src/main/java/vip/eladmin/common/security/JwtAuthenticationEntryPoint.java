package vip.eladmin.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import vip.eladmin.common.exception.ApiError;
import vip.eladmin.common.utils.JsonUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 未认证统一 JSON 响应（401）
 */
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiError error = ApiError.error(HttpServletResponse.SC_UNAUTHORIZED, "登录状态已过期，请重新登录");
        response.getWriter().write(JsonUtils.toJson(error));
    }
}
