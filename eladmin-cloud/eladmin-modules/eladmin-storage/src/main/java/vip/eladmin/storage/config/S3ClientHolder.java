package vip.eladmin.storage.config;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.utils.StringUtils;
import java.net.URI;

/**
 * S3 客户端延迟持有器：未配置凭据时不阻断微服务启动，实际调用存储接口时给出明确配置提示
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class S3ClientHolder {

    private final StorageS3Properties properties;
    private volatile S3Client s3Client;
    private volatile S3Presigner s3Presigner;

    public boolean isConfigured() {
        return StringUtils.isNotBlank(properties.getEndpoint())
                && StringUtils.isNotBlank(properties.getAccessKey())
                && StringUtils.isNotBlank(properties.getSecretKey());
    }

    public S3Client getClient() {
        ensureConfigured();
        S3Client current = this.s3Client;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (this.s3Client == null) {
                S3Configuration s3Config = S3Configuration.builder()
                        .pathStyleAccessEnabled(properties.isPathStyleAccess())
                        .build();
                this.s3Client = S3Client.builder()
                        .region(Region.of(resolveRegion()))
                        .endpointOverride(URI.create(properties.getEndpoint().trim()))
                        .credentialsProvider(StaticCredentialsProvider.create(
                                AwsBasicCredentials.create(properties.getAccessKey().trim(), properties.getSecretKey().trim())))
                        .serviceConfiguration(s3Config)
                        .build();
            }
            return this.s3Client;
        }
    }

    public S3Presigner getPresigner() {
        ensureConfigured();
        S3Presigner current = this.s3Presigner;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (this.s3Presigner == null) {
                S3Configuration s3Config = S3Configuration.builder()
                        .pathStyleAccessEnabled(properties.isPathStyleAccess())
                        .build();
                this.s3Presigner = S3Presigner.builder()
                        .region(Region.of(resolveRegion()))
                        .endpointOverride(URI.create(properties.getEndpoint().trim()))
                        .credentialsProvider(StaticCredentialsProvider.create(
                                AwsBasicCredentials.create(properties.getAccessKey().trim(), properties.getSecretKey().trim())))
                        .serviceConfiguration(s3Config)
                        .build();
            }
            return this.s3Presigner;
        }
    }

    public String buildPublicUrl(String bucket, String objectKey) {
        String base = StringUtils.isNotBlank(properties.getDomain())
                ? properties.getDomain().trim()
                : properties.getEndpoint().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String normalizedKey = objectKey.startsWith("/") ? objectKey.substring(1) : objectKey;
        if (properties.isPathStyleAccess()) {
            return base + "/" + bucket + "/" + normalizedKey;
        }
        return base + "/" + normalizedKey;
    }

    private void ensureConfigured() {
        if (!isConfigured()) {
            log.warn("对象存储尚未配置（请检查 Nacos 中的 eladmin.s3.endpoint / access-key / secret-key 配置）");
            throw new BadRequestException("文件存储尚未配置，请联系管理员");
        }
    }

    private String resolveRegion() {
        return StringUtils.isNotBlank(properties.getRegion()) ? properties.getRegion().trim() : "us-east-1";
    }

    @PreDestroy
    public void close() {
        if (this.s3Client != null) {
            this.s3Client.close();
        }
        if (this.s3Presigner != null) {
            this.s3Presigner.close();
        }
    }
}
