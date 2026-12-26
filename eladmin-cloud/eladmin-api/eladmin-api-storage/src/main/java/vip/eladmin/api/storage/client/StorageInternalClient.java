package vip.eladmin.api.storage.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.DeleteExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * 对象存储服务内部声明式 HTTP 客户端
 */
@HttpExchange("/storage/internal")
public interface StorageInternalClient {

    /**
     * 按对象键删除 S3 对象
     */
    @DeleteExchange("/object")
    void deleteByObjectKey(@RequestParam("objectKey") String objectKey);
}
