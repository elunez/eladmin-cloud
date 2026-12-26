package vip.eladmin.api.system.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import vip.eladmin.api.system.adapter.RemoteConfigApi;
import vip.eladmin.api.system.adapter.RemoteDataScopeProvider;
import vip.eladmin.api.system.adapter.RemoteLogEventDispatcher;
import vip.eladmin.api.system.adapter.RemoteSystemSpiAdapters;
import vip.eladmin.api.system.client.SystemInternalClient;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.api.DataScopeProvider;
import vip.eladmin.common.api.LogEventDispatcher;
import vip.eladmin.common.api.MailApi;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.config.InternalRestClientFactory;
import vip.eladmin.common.utils.RedisUtils;

/**
 * 系统服务内部 RPC 客户端及远端 SPI 适配器自动装配（仅使用 LoadBalancerInterceptor，不污染全局 RestClient.Builder）
 */
@AutoConfiguration
public class EladminApiSystemAutoConfiguration {

    @Value("${eladmin.services.system-url:http://eladmin-system}")
    private String systemServiceUrl;

    @Bean
    @ConditionalOnMissingBean
    public SystemInternalClient systemInternalClient(
            InternalRestClientFactory clients, ObjectProvider<LoadBalancerInterceptor> loadBalancer) {
        RestClient restClient = clients.create(systemServiceUrl, loadBalancer.getIfAvailable());
        HttpServiceProxyFactory factory = HttpServiceProxyFactory
                .builderFor(RestClientAdapter.create(restClient))
                .build();
        return factory.createClient(SystemInternalClient.class);
    }

    @Bean
    @ConditionalOnMissingBean(UserApi.class)
    public UserApi remoteUserApi(SystemInternalClient client) {
        return new RemoteSystemSpiAdapters.RemoteUserApi(client);
    }

    @Bean
    @ConditionalOnMissingBean(ConfigApi.class)
    public ConfigApi remoteConfigApi(SystemInternalClient client, ObjectProvider<RedisUtils> redisUtilsProvider) {
        return new RemoteConfigApi(client, redisUtilsProvider);
    }

    @Bean
    @ConditionalOnMissingBean(DataScopeProvider.class)
    public DataScopeProvider remoteDataScopeProvider(SystemInternalClient client) {
        return new RemoteDataScopeProvider(client);
    }

    @Bean
    @ConditionalOnMissingBean(MailApi.class)
    public MailApi remoteMailApi(SystemInternalClient client) {
        return new RemoteSystemSpiAdapters.RemoteMailApi(client);
    }

    @Bean
    @ConditionalOnMissingBean(LogEventDispatcher.class)
    public LogEventDispatcher remoteLogEventDispatcher(SystemInternalClient client) {
        return new RemoteLogEventDispatcher(client);
    }
}
