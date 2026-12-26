package vip.eladmin.gateway.handler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import vip.eladmin.common.exception.ApiError;
import vip.eladmin.common.utils.JsonUtils;
import java.nio.charset.StandardCharsets;

/**
 * 网关全局异常处理器：统一返回与前端 request.js 对齐的 ApiError JSON 格式
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@Component
public class GatewayExceptionHandler implements ErrorWebExceptionHandler {

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(ex);
        }
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        String message = "服务异常，请稍后重试";

        if (ex instanceof ResponseStatusException rse) {
            HttpStatusCode code = rse.getStatusCode();
            HttpStatus resolved = HttpStatus.resolve(code.value());
            if (resolved != null) {
                status = resolved;
            }
            if (status == HttpStatus.NOT_FOUND) {
                message = "请求的接口不存在";
            } else if (status == HttpStatus.SERVICE_UNAVAILABLE) {
                log.warn("目标服务暂不可用 [{}]: {}", exchange.getRequest().getURI().getPath(), rse.getReason());
                message = "当前服务暂不可用，请稍后重试";
            } else if (status == HttpStatus.GATEWAY_TIMEOUT) {
                log.warn("网关请求超时 [{}]: {}", exchange.getRequest().getURI().getPath(), rse.getReason());
                message = "服务响应超时，请稍后重试";
            } else if (status == HttpStatus.METHOD_NOT_ALLOWED) {
                message = "不支持的请求方式";
            } else {
                log.warn("网关状态异常 [{}] status={}: {}", exchange.getRequest().getURI().getPath(), status.value(), rse.getReason());
                message = "请求处理失败，请稍后重试";
            }
        } else {
            log.error("网关请求异常 [{}]: {}", exchange.getRequest().getURI(), ex.getMessage(), ex);
        }

        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = JsonUtils.toJson(ApiError.error(status.value(), message)).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
