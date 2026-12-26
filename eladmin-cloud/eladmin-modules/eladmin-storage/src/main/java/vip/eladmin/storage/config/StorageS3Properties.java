package vip.eladmin.storage.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * S3 协议对象存储配置（兼容 MinIO / RustFS / 阿里云 OSS / 腾讯云 COS / AWS S3）
 */
@Data
@ConfigurationProperties(prefix = "eladmin.s3")
public class StorageS3Properties {

    /** 地域标识（MinIO 可填 us-east-1） */
    private String region = "us-east-1";

    /** S3 服务端点（如 http://127.0.0.1:9000） */
    private String endpoint = "";

    /** 公开访问域名（用于拼接头像/公开图片访问 URL，留空时回退 endpoint） */
    private String domain = "";

    /** 访问密钥 AccessKey */
    private String accessKey = "";

    /** 密钥 SecretKey */
    private String secretKey = "";

    /** 公开读存储桶（头像、富文本图片等公开资源） */
    private String publicBucket = "eladmin-public";

    /** 私有存储桶（普通受保护业务文件，通过预签名或流式下载访问） */
    private String privateBucket = "eladmin-private";

    /** 是否强制使用 Path-Style 访问（本地 MinIO 需为 true，阿里云 OSS/腾讯云 COS 通常为 false） */
    private boolean pathStyleAccess = true;

    /** 按日期分目录格式 */
    private String timeFormat = "yyyy-MM";

    /** 私有文件预签名下载链接有效期（秒） */
    private long presignExpirationSeconds = 300L;
}
