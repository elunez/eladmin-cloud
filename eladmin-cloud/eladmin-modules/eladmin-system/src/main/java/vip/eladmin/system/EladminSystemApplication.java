package vip.eladmin.system;

import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import vip.eladmin.common.config.properties.RsaProperties;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * ELADMIN Cloud 系统核心微服务启动类
 */
@Slf4j
@EnableDiscoveryClient
@EnableTransactionManagement
@MapperScan("vip.eladmin.system.mapper")
@EnableConfigurationProperties(RsaProperties.class)
@SpringBootApplication
public class EladminSystemApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(EladminSystemApplication.class, args);
        String port = context.getEnvironment().getProperty("server.port", "8020");
        log.info("ELADMIN Cloud System Service started on port: {}", port);
    }
}
