package vip.eladmin.gateway.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import vip.eladmin.common.config.properties.InternalAuthProperties;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.exception.ApiError;
import vip.eladmin.common.monitor.NodeMonitorCollector;

/**
 * 网关节点内部监控采集端点（WebFlux 实现，严格校验 X-Internal-Token 防外部直接访问）
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/monitor")
public class GatewayInternalMonitorController {

    private final NodeMonitorCollector nodeMonitorCollector;
    private final InternalAuthProperties internalAuthProperties;

    @GetMapping("/node")
    public Mono<ResponseEntity<Object>> collectNodeSnapshot(
            @RequestHeader(value = SecurityConstants.HEADER_INTERNAL_TOKEN, required = false) String internalToken) {
        if (!internalAuthProperties.matchesSecret(internalToken)) {
            return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiError.error(HttpStatus.FORBIDDEN.value(), "禁止外部直接访问内部服务接口")));
        }
        return Mono.fromCallable(() -> (Object) nodeMonitorCollector.collect())
                .subscribeOn(Schedulers.boundedElastic())
                .map(ResponseEntity::ok);
    }
}
