package vip.eladmin.common.config.web;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.SortHandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import vip.eladmin.common.utils.JsonUtils;

/**
 * 下游业务微服务 WebMvc 公共配置（跨域统一由 Gateway 处理，本地磁盘静态映射已移除）
 */
@Configuration
public class ConfigurerAdapter implements WebMvcConfigurer {

    private final String sortParameter;
    private final ObjectProvider<SortHandlerMethodArgumentResolver> sortResolver;

    public ConfigurerAdapter(@Value("${spring.data.web.sort.sort-parameter:sort}") String sortParameter,
                             ObjectProvider<SortHandlerMethodArgumentResolver> sortResolver) {
        this.sortParameter = sortParameter;
        this.sortResolver = sortResolver;
    }

    @Bean
    public JsonMapperBuilderCustomizer jsonMapperBuilderCustomizer() {
        return JsonUtils::applyDefaults;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SortParameterInterceptor(sortParameter, sortResolver::getObject));
    }
}
