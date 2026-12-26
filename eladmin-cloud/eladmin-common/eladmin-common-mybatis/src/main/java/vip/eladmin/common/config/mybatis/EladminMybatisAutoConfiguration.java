package vip.eladmin.common.config.mybatis;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusInnerInterceptorAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import vip.eladmin.common.config.RemoveDruidAdConfig;

/**
 * MyBatis-Plus、数据权限拦截器与 Druid 监控配置自动装配
 */
@AutoConfiguration(before = {
        MybatisPlusInnerInterceptorAutoConfiguration.class,
        MybatisPlusAutoConfiguration.class
})
@Import({MybatisPlusConfig.class, RemoveDruidAdConfig.class})
public class EladminMybatisAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public MyMetaObjectHandler myMetaObjectHandler() {
        return new MyMetaObjectHandler();
    }
}
