package vip.eladmin.gen;

import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * ELADMIN Cloud 代码生成微服务启动类
 */
@Slf4j
@EnableDiscoveryClient
@EnableTransactionManagement
@MapperScan("vip.eladmin.gen.mapper")
@SpringBootApplication
public class EladminGenApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(EladminGenApplication.class, args);
        String port = context.getEnvironment().getProperty("server.port", "8050");
        log.info("ELADMIN Cloud Generator Service started on port: {}", port);
    }
}
