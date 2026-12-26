package vip.eladmin.api.storage.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import vip.eladmin.api.storage.adapter.RemoteStorageApi;
import vip.eladmin.api.storage.client.StorageInternalClient;
import vip.eladmin.common.api.StorageApi;
import vip.eladmin.common.config.InternalRestClientFactory;

/**
 * 对象存储内部 RPC 客户端自动装配
 */
@AutoConfiguration
public class EladminApiStorageAutoConfiguration {

    @Value("${eladmin.services.storage-url:http://eladmin-storage}")
    private String storageServiceUrl;

    @Bean
    @ConditionalOnMissingBean(name = "storageInternalRestClient")
    public RestClient storageInternalRestClient(
            InternalRestClientFactory clients, ObjectProvider<LoadBalancerInterceptor> loadBalancer) {
        return clients.create(storageServiceUrl, loadBalancer.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    public StorageInternalClient storageInternalClient(RestClient storageInternalRestClient) {
        HttpServiceProxyFactory factory = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(storageInternalRestClient))
                .build();
        return factory.createClient(StorageInternalClient.class);
    }

    @Bean
    @ConditionalOnMissingBean(StorageApi.class)
    public StorageApi remoteStorageApi(RestClient storageInternalRestClient,
                                       StorageInternalClient storageInternalClient) {
        return new RemoteStorageApi(storageInternalRestClient, storageInternalClient);
    }
}
