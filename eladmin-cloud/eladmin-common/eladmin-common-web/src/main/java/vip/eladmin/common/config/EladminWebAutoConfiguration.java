package vip.eladmin.common.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.servlet.autoconfigure.MultipartAutoConfiguration;
import org.springframework.context.annotation.Import;
import vip.eladmin.common.config.web.ConfigurerAdapter;
import vip.eladmin.common.config.web.MultipartConfig;
import vip.eladmin.common.config.web.QueryCustomizer;
import vip.eladmin.common.exception.GlobalExceptionHandler;

/**
 * 下游 WebMVC 公共配置自动装配
 */
@AutoConfiguration(before = {
        MultipartAutoConfiguration.class,
        JacksonAutoConfiguration.class,
        TaskExecutionAutoConfiguration.class
})
@Import({
        AsyncExecutor.class,
        ConfigurerAdapter.class,
        MultipartConfig.class,
        QueryCustomizer.class,
        GlobalExceptionHandler.class
})
public class EladminWebAutoConfiguration {
}
