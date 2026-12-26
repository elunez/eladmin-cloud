package vip.eladmin.common.config.doc;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.AnnotationUtils;
import vip.eladmin.common.annotation.rest.AnonymousAccess;
import java.util.HashSet;
import java.util.Set;

/**
 * 下游微服务 OpenAPI 3 / SpringDoc 公共自动装配（由 Gateway Knife4j 5.0 聚合展示）
 */
@AutoConfiguration
public class OpenApiAutoConfiguration {

    @Value("${jwt.header:Authorization}")
    private String tokenHeader;

    @Value("${spring.application.name:eladmin-service}")
    private String serviceName;

    @Bean
    @ConditionalOnMissingBean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("ELADMIN Cloud - " + serviceName)
                        .description("ELADMIN Cloud 微服务接口文档")
                        .version("1.0.0"))
                .components(new Components().addSecuritySchemes(
                        tokenHeader,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name(tokenHeader)
                ));
    }

    @Bean
    @ConditionalOnMissingBean
    public OperationCustomizer securityOperationCustomizer() {
        return (operation, handlerMethod) -> {
            boolean anonymous = AnnotationUtils.findAnnotation(handlerMethod.getMethod(), AnonymousAccess.class) != null
                    || AnnotationUtils.findAnnotation(handlerMethod.getBeanType(), AnonymousAccess.class) != null;
            if (!anonymous) {
                operation.addSecurityItem(new SecurityRequirement().addList(tokenHeader));
            }
            return operation;
        };
    }

    @Bean
    @ConditionalOnMissingBean(name = "internalPathOpenApiCustomizer")
    public OpenApiCustomizer internalPathOpenApiCustomizer() {
        return openApi -> {
            if (openApi.getPaths() == null || openApi.getPaths().isEmpty()) {
                return;
            }
            boolean removed = openApi.getPaths().keySet().removeIf(
                    path -> path != null && (path.startsWith("/internal/") || path.contains("/internal/")));
            if (removed && openApi.getTags() != null && !openApi.getTags().isEmpty()) {
                Set<String> usedTags = new HashSet<>();
                openApi.getPaths().values().forEach(pathItem -> {
                    if (pathItem != null) {
                        pathItem.readOperations().forEach(op -> {
                            if (op != null && op.getTags() != null) {
                                usedTags.addAll(op.getTags());
                            }
                        });
                    }
                });
                openApi.getTags().removeIf(tag -> tag != null && !usedTags.contains(tag.getName()));
            }
        };
    }
}
