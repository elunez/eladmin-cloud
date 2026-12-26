package vip.eladmin.quartz.task;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import vip.eladmin.common.config.InternalRestClientFactory;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.utils.StringUtils;

/**
 * 跨微服务定时任务内部回调执行器（可按需在 QuartzTasksConfig 中为受信任服务路径注册白名单任务）
 */
@Slf4j
@Component
public class RemoteServiceTask {

    private final RestClient loadBalancedRestClient;

    public RemoteServiceTask(InternalRestClientFactory clients, ObjectProvider<LoadBalancerInterceptor> loadBalancer) {
        this.loadBalancedRestClient = clients.create(null, loadBalancer.getIfAvailable());
    }

    /**
     * 触发指定微服务的内部 POST 定时任务端点（仅限在 QuartzTasksConfig 显式绑定白名单，禁止直接暴露给任意 URL）
     *
     * @param serviceId    Nacos 服务名（如 eladmin-system）
     * @param internalPath 内部路径（必须包含 /internal/）
     * @param params       可选 JSON/文本参数
     */
    public void invokePost(String serviceId, String internalPath, String params) {
        if (StringUtils.isBlank(serviceId) || StringUtils.isBlank(internalPath) || !internalPath.contains("/internal/")) {
            throw new BadRequestException("非法的跨服务任务目标路径");
        }
        String normalizedPath = internalPath.startsWith("/") ? internalPath : "/" + internalPath;
        String url = "http://" + serviceId.trim() + normalizedPath;
        log.info("触发跨微服务定时任务回调: {}", url);
        loadBalancedRestClient.post()
                .uri(url)
                .body(params == null ? "" : params)
                .retrieve()
                .toBodilessEntity();
    }
}
