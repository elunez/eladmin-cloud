package vip.eladmin.gateway;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.ConfigurableApplicationContext;
import vip.eladmin.gateway.config.GatewayProperties;

/**
 * ELADMIN Cloud 统一网关启动类（Spring Cloud Gateway WebFlux）
 */
@Slf4j
@EnableDiscoveryClient
@SpringBootApplication
@EnableConfigurationProperties(GatewayProperties.class)
public class EladminGatewayApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(EladminGatewayApplication.class, args);
        String port = context.getEnvironment().getProperty("server.port", "8000");
        log.info("---------------------------------------------");
        log.info("ELADMIN Cloud Gateway started on port: {}", port);
        log.info("Knife4j Docs: http://localhost:{}/doc.html", port);
        log.info("---------------------------------------------");
    }
}
