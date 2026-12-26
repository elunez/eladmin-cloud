package vip.eladmin.common.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;

/**
 * 对象存储跨服务 SPI 接口（由 eladmin-storage 提供实现，eladmin-api-storage 提供远程客户端）
 */
public interface StorageApi {

    /**
     * 上传头像等公开图片到对象存储
     *
     * @param originalFilename 原始文件名
     * @param contentType      MIME 类型
     * @param content          文件字节内容
     * @param directory        目标前缀目录（如 avatar）
     * @return 上传结果（含公开 URL 与 objectKey）
     */
    UploadResult uploadPublic(String originalFilename, String contentType, byte[] content, String directory);

    /**
     * 按对象键删除对象（用于替换旧头像后清理）
     *
     * @param objectKey S3 对象键
     */
    void deleteByObjectKey(String objectKey);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadResult implements Serializable {
        private static final long serialVersionUID = 1L;
        private Long storageId;
        private String bucket;
        private String objectKey;
        private String url;
        private String name;
        private Long size;
    }
}
