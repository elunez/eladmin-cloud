package vip.eladmin.common.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.context.annotation.PropertySource;
import org.springframework.web.client.RestClient;
import oshi.SystemInfo;
import vip.eladmin.common.config.properties.InternalAuthProperties;
import vip.eladmin.common.config.properties.JwtProperties;
import vip.eladmin.common.monitor.NodeMonitorCollector;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.SpringBeanHolder;

/**
 * 公共核心自动装配（零 Servlet/DB 依赖，Gateway 与所有业务服务通用）
 */
@AutoConfiguration
@EnableConfigurationProperties({JwtProperties.class, InternalAuthProperties.class})
public class EladminCoreAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SpringBeanHolder springBeanHolder() {
        return new SpringBeanHolder();
    }

    @Configuration(proxyBeanMethods = false)
    @Profile("dev & !prod")
    @PropertySource("classpath:eladmin-dev.properties")
    static class DevelopmentDefaults {
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public InternalRestClientFactory internalRestClientFactory(
            ObjectProvider<RestClient.Builder> builders, InternalAuthProperties auth,
            @Value("${eladmin.services.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${eladmin.services.read-timeout-ms:15000}") int readTimeoutMs) {
        return new InternalRestClientFactory(builders, auth, connectTimeoutMs, readTimeoutMs);
    }

    @Bean
    @ConditionalOnMissingBean
    public JwtTokenHelper jwtTokenHelper(JwtProperties jwtProperties) {
        return new JwtTokenHelper(jwtProperties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnClass(SystemInfo.class)
    public NodeMonitorCollector nodeMonitorCollector() {
        return new NodeMonitorCollector();
    }
}
