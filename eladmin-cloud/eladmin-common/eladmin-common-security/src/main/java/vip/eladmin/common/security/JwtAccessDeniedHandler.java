package vip.eladmin.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import vip.eladmin.common.exception.ApiError;
import vip.eladmin.common.utils.JsonUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 权限不足统一 JSON 响应（403）
 */
public class JwtAccessDeniedHandler implements AccessDeniedHandler {

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiError error = ApiError.error(HttpServletResponse.SC_FORBIDDEN, "无访问权限");
        response.getWriter().write(JsonUtils.toJson(error));
    }
}
