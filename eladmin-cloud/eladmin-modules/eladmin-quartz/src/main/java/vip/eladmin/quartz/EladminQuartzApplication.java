package vip.eladmin.quartz;

import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * ELADMIN Cloud 分布式定时任务微服务启动类
 */
@Slf4j
@EnableDiscoveryClient
@EnableTransactionManagement
@MapperScan("vip.eladmin.quartz.mapper")
@SpringBootApplication
public class EladminQuartzApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(EladminQuartzApplication.class, args);
        String port = context.getEnvironment().getProperty("server.port", "8040");
        log.info("ELADMIN Cloud Quartz Service started on port: {}", port);
    }
}
