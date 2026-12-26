package vip.eladmin.storage.controller;

import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vip.eladmin.common.annotation.InnerAuth;
import vip.eladmin.common.api.StorageApi;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.storage.service.StorageFileService;
import java.io.IOException;

/**
 * 对象存储服务内部 RPC 端点（供 eladmin-system 头像上传等内部调用）
 */
@Slf4j
@Hidden
@InnerAuth
@RestController
@RequiredArgsConstructor
@RequestMapping("/storage/internal")
public class InternalStorageController {

    private final StorageFileService storageFileService;

    @PostMapping("/upload/public")
    public StorageApi.UploadResult uploadPublic(@RequestParam("file") MultipartFile file,
                                                @RequestParam(value = "directory", required = false) String directory) {
        try {
            return storageFileService.uploadPublic(
                    file.getOriginalFilename(), file.getContentType(), file.getBytes(), directory);
        } catch (IOException e) {
            log.error("读取内部上传文件内容失败: {}", e.getMessage(), e);
            throw new BadRequestException("读取上传文件失败，请重试");
        }
    }

    @DeleteMapping("/object")
    public void deleteByObjectKey(@RequestParam("objectKey") String objectKey) {
        storageFileService.deleteByObjectKey(objectKey);
    }
}
