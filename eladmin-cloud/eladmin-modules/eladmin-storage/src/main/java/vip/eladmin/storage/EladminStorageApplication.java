package vip.eladmin.storage;

import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import vip.eladmin.storage.config.StorageS3Properties;

/**
 * ELADMIN Cloud 对象存储微服务启动类（纯 S3 / MinIO 协议）
 */
@Slf4j
@EnableDiscoveryClient
@EnableTransactionManagement
@MapperScan("vip.eladmin.storage.mapper")
@EnableConfigurationProperties(StorageS3Properties.class)
@SpringBootApplication
public class EladminStorageApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(EladminStorageApplication.class, args);
        String port = context.getEnvironment().getProperty("server.port", "8030");
        log.info("ELADMIN Cloud Storage Service started on port: {}", port);
    }
}
