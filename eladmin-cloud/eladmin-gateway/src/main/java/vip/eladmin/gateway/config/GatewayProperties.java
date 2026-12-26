package vip.eladmin.gateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 网关路由白名单与代理信任配置
 */
@Data
@ConfigurationProperties(prefix = "eladmin.gateway")
public class GatewayProperties {

    /**
     * 无需携带登录令牌即可放行的外部路径白名单（Ant 路径匹配）
     */
    private List<String> whitelist = new ArrayList<>(Arrays.asList(
            "/api/auth/login",
            "/api/auth/code",
            "/api/auth/logout",
            "/api/system/config/site",
            "/api/system/webSocket/**",
            "/doc.html",
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/swagger-resources/**",
            "/webjars/**",
            "/v3/api-docs/**",
            "/api/*/v3/api-docs/**",
            "/actuator/health"
    ));

    /**
     * 是否信任前置反向代理（如 Nginx）写入的 X-Real-IP / X-Forwarded-For；
     * 直连网关时应保持 false，避免客户端伪造来源 IP
     */
    private boolean trustForwardHeaders = false;

    /** 只信任直接连接到网关的指定代理地址。 */
    private List<String> trustedProxies = new ArrayList<>(Arrays.asList("127.0.0.1", "::1"));
}
