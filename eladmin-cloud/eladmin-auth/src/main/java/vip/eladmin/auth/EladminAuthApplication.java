package vip.eladmin.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import vip.eladmin.common.config.properties.RsaProperties;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * ELADMIN Cloud 认证授权中心启动类（无数据库依赖）
 */
@Slf4j
@EnableDiscoveryClient
@EnableConfigurationProperties(RsaProperties.class)
@SpringBootApplication
public class EladminAuthApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(EladminAuthApplication.class, args);
        String port = context.getEnvironment().getProperty("server.port", "8010");
        log.info("ELADMIN Cloud Auth Service started on port: {}", port);
    }
}
