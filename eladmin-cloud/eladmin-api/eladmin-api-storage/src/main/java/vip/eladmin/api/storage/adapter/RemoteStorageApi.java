package vip.eladmin.api.storage.adapter;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.client.RestClient;
import vip.eladmin.api.storage.client.StorageInternalClient;
import vip.eladmin.common.api.StorageApi;
import vip.eladmin.common.utils.StringUtils;

/**
 * 远程 StorageApi 适配器：以 multipart/form-data 上传公开资源（如头像），删除走声明式 @DeleteExchange
 */
@RequiredArgsConstructor
public class RemoteStorageApi implements StorageApi {

    private final RestClient storageRestClient;
    private final StorageInternalClient storageInternalClient;

    @Override
    public UploadResult uploadPublic(String originalFilename, String contentType, byte[] content, String directory) {
        MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
        String safeName = StringUtils.isNotBlank(originalFilename) ? originalFilename : "file.bin";
        ByteArrayResource resource = new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return safeName;
            }
        };
        MediaType partMediaType = MediaType.APPLICATION_OCTET_STREAM;
        if (StringUtils.isNotBlank(contentType)) {
            try {
                partMediaType = MediaType.parseMediaType(contentType);
            } catch (Exception ignored) {
            }
        }
        bodyBuilder.part("file", resource, partMediaType);
        if (StringUtils.isNotBlank(directory)) {
            bodyBuilder.part("directory", directory);
        }
        return storageRestClient.post()
                .uri("/storage/internal/upload/public")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(bodyBuilder.build())
                .retrieve()
                .body(UploadResult.class);
    }

    @Override
    public void deleteByObjectKey(String objectKey) {
        if (StringUtils.isBlank(objectKey)) {
            return;
        }
        storageInternalClient.deleteByObjectKey(objectKey);
    }
}
