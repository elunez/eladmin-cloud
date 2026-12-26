package vip.eladmin.common.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import vip.eladmin.common.api.LogEventDispatcher;
import vip.eladmin.common.aspect.LogAspect;

/**
 * 操作日志切面自动装配
 */
@AutoConfiguration
public class EladminLogAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LogAspect logAspect(ObjectProvider<LogEventDispatcher> dispatcherProvider,
                               ApplicationEventPublisher eventPublisher) {
        return new LogAspect(dispatcherProvider, eventPublisher);
    }
}
