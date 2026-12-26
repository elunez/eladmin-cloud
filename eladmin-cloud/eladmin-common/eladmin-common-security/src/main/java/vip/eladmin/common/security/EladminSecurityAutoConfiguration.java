package vip.eladmin.common.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.core.GrantedAuthorityDefaults;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.HeaderWriterFilter;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.config.AuthorityConfig;
import vip.eladmin.common.config.properties.InternalAuthProperties;
import vip.eladmin.common.enums.RequestMethodEnum;
import vip.eladmin.common.monitor.NodeMonitorCollector;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.AnonTagUtils;
import vip.eladmin.common.utils.RedisUtils;
import java.util.Map;
import java.util.Set;

/**
 * 资源微服务统一 Spring Security 自动装配（无状态、无下游 CORS、自动放行 @AnonymousAccess、支持网关透传与 @InnerAuth）
 */
@AutoConfiguration(before = {
        ServletWebSecurityAutoConfiguration.class,
        SecurityAutoConfiguration.class,
        UserDetailsServiceAutoConfiguration.class
})
@EnableMethodSecurity(securedEnabled = true)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class EladminSecurityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public GrantedAuthorityDefaults grantedAuthorityDefaults() {
        return new GrantedAuthorityDefaults("");
    }

    @Bean
    @ConditionalOnMissingBean
    public PasswordEncoder passwordEncoder() {
        return new BoundedBCryptPasswordEncoder();
    }

    @Bean(name = "el")
    @ConditionalOnMissingBean(name = "el")
    public AuthorityConfig authorityConfig() {
        return new AuthorityConfig();
    }

    @Bean
    @ConditionalOnMissingBean
    public UserContextCache userContextCache(RedisUtils redisUtils) {
        return new UserContextCache(redisUtils);
    }

    @Bean
    @ConditionalOnMissingBean
    public InnerAuthAspect innerAuthAspect(InternalAuthProperties internalAuthProperties) {
        return new InnerAuthAspect(internalAuthProperties);
    }

    @Bean
    @ConditionalOnMissingBean
    public JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint() {
        return new JwtAuthenticationEntryPoint();
    }

    @Bean
    @ConditionalOnMissingBean
    public JwtAccessDeniedHandler jwtAccessDeniedHandler() {
        return new JwtAccessDeniedHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public SecurityExceptionHandler securityExceptionHandler() {
        return new SecurityExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public InternalMonitorController internalMonitorController(NodeMonitorCollector nodeMonitorCollector) {
        return new InternalMonitorController(nodeMonitorCollector);
    }

    @Bean
    @ConditionalOnMissingBean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity,
                                                   ApplicationContext applicationContext,
                                                   InternalAuthProperties internalAuthProperties,
                                                   JwtTokenHelper jwtTokenHelper,
                                                   RedisUtils redisUtils,
                                                   UserContextCache userContextCache,
                                                   ObjectProvider<UserApi> userApiProvider,
                                                   JwtAuthenticationEntryPoint authenticationEntryPoint,
                                                   JwtAccessDeniedHandler accessDeniedHandler) throws Exception {
        Map<String, Set<String>> anonymousUrls = AnonTagUtils.getAnonymousUrl(applicationContext);
        GatewayHeaderAuthenticationFilter authFilter = new GatewayHeaderAuthenticationFilter(
                internalAuthProperties, jwtTokenHelper, redisUtils, userContextCache, userApiProvider);

        return httpSecurity
                .csrf(AbstractHttpConfigurer::disable)
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .headers(headers -> {
                    headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::disable);
                    // CVE-2026-22732：在响应提交前写入默认安全头
                    headers.addObjectPostProcessor(new ObjectPostProcessor<HeaderWriterFilter>() {
                        @Override
                        public <O extends HeaderWriterFilter> O postProcess(O filter) {
                            filter.setShouldWriteHeadersEagerly(true);
                            return filter;
                        }
                    });
                })
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                            .requestMatchers(
                                    "/doc.html",
                                    "/swagger-ui.html",
                                    "/swagger-ui/**",
                                    "/swagger-resources/**",
                                    "/webjars/**",
                                    "/v3/api-docs/**",
                                    "/*/v3/api-docs/**",
                                    "/druid/**",
                                    "/actuator/health",
                                    "/actuator/info",
                                    "/*/webSocket/**"
                            ).permitAll();
                    permitAnonymous(auth, HttpMethod.GET, anonymousUrls.get(RequestMethodEnum.GET.getType()));
                    permitAnonymous(auth, HttpMethod.POST, anonymousUrls.get(RequestMethodEnum.POST.getType()));
                    permitAnonymous(auth, HttpMethod.PUT, anonymousUrls.get(RequestMethodEnum.PUT.getType()));
                    permitAnonymous(auth, HttpMethod.PATCH, anonymousUrls.get(RequestMethodEnum.PATCH.getType()));
                    permitAnonymous(auth, HttpMethod.DELETE, anonymousUrls.get(RequestMethodEnum.DELETE.getType()));
                    permitAnonymous(auth, null, anonymousUrls.get(RequestMethodEnum.ALL.getType()));
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(authFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private void permitAnonymous(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth,
                                 HttpMethod method, Set<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return;
        }
        String[] patterns = urls.toArray(new String[0]);
        if (method == null) {
            auth.requestMatchers(patterns).permitAll();
        } else {
            auth.requestMatchers(method, patterns).permitAll();
        }
    }
}
