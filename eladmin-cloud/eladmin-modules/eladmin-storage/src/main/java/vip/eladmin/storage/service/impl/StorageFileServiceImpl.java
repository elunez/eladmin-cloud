package vip.eladmin.storage.service.impl;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.constant.SysConfigKeys;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.utils.FileUtil;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.storage.config.S3ClientHolder;
import vip.eladmin.storage.config.StorageS3Properties;
import vip.eladmin.storage.mapper.StorageFileMapper;
import vip.eladmin.storage.model.entity.StorageFile;
import vip.eladmin.storage.model.query.StorageFileQueryCriteria;
import vip.eladmin.storage.model.req.StorageFileUpdateReq;
import vip.eladmin.storage.model.resp.StorageFileExportVo;
import vip.eladmin.storage.model.resp.StorageFileVo;
import vip.eladmin.storage.service.StorageFileService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 纯 S3 协议对象存储实现（支持 MinIO / 云 OSS / COS，区分公开与私有存储桶，支持流式下载与预签名链接）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorageFileServiceImpl extends ServiceImpl<StorageFileMapper, StorageFile> implements StorageFileService {

    private static final int MAX_NAME_LENGTH = 255;
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("gif", "jpg", "jpeg", "png", "webp", "bmp");

    private final S3ClientHolder s3ClientHolder;
    private final StorageS3Properties s3Properties;
    private final StorageFileMapper storageFileMapper;
    private final ConfigApi configApi;

    @Override
    public PageResult<StorageFileVo> queryAll(StorageFileQueryCriteria criteria, Page<Object> page) {
        IPage<StorageFile> result = storageFileMapper.findAll(criteria, page);
        return PageUtil.toPage(StorageFileVo.fromList(result.getRecords()), result.getTotal());
    }

    @Override
    public List<StorageFileVo> queryAll(StorageFileQueryCriteria criteria) {
        return StorageFileVo.fromList(storageFileMapper.findAll(criteria));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public StorageFileVo upload(MultipartFile file, boolean isPublic, String directory) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("上传文件不能为空");
        }
        int maxSizeMb = Math.max(1, configApi.getInt(SysConfigKeys.FILE_MAX_SIZE, 100));
        FileUtil.checkSize(maxSizeMb, file.getSize());
        try (InputStream inputStream = file.getInputStream()) {
            StorageFile saved = doUpload(
                    file.getOriginalFilename(),
                    file.getContentType(),
                    file.getSize(),
                    inputStream,
                    isPublic,
                    directory
            );
            return StorageFileVo.from(saved);
        } catch (IOException e) {
            log.error("读取上传文件失败: {}", e.getMessage(), e);
            throw new BadRequestException("读取上传文件失败，请重试");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public StorageFileVo uploadPicture(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("上传图片不能为空");
        }
        String suffix = FileUtil.getUploadExtension(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        if (!IMAGE_EXTENSIONS.contains(suffix)) {
            throw new BadRequestException("仅支持上传图片格式（gif / jpg / jpeg / png / webp / bmp）");
        }
        return upload(file, true, "pictures");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UploadResult uploadPublic(String originalFilename, String contentType, byte[] content, String directory) {
        if (content == null || content.length == 0) {
            throw new BadRequestException("上传文件内容不能为空");
        }
        StorageFile saved = doUpload(
                originalFilename,
                contentType,
                content.length,
                new ByteArrayInputStream(content),
                true,
                StringUtils.isBlank(directory) ? "public" : directory
        );
        return UploadResult.builder()
                .storageId(saved.getId())
                .bucket(saved.getBucket())
                .objectKey(saved.getObjectKey())
                .url(saved.getUrl())
                .name(saved.getName())
                .size(saved.getSize())
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByObjectKey(String objectKey) {
        if (StringUtils.isBlank(objectKey)) {
            return;
        }
        StorageFile record = storageFileMapper.findByObjectKey(objectKey.trim());
        String bucket = record != null && StringUtils.isNotBlank(record.getBucket())
                ? record.getBucket()
                : s3Properties.getPublicBucket();
        try {
            s3ClientHolder.getClient().deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(objectKey.trim())
                    .build());
        } catch (Exception e) {
            log.error("删除 S3 对象失败，bucket={}, key={}", bucket, objectKey, e);
            throw new BadRequestException("删除文件失败，已保留文件记录，请稍后重试");
        }
        if (record != null && record.getId() != null) {
            storageFileMapper.deleteById(record.getId());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateName(StorageFileUpdateReq req) {
        StorageFile existing = storageFileMapper.selectById(req.getId());
        if (existing == null) {
            throw new BadRequestException("文件记录不存在");
        }
        String trimmed = req.getName().trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw new BadRequestException("文件名长度须在 1~255 个字符之间");
        }
        StorageFile update = new StorageFile();
        update.setId(existing.getId());
        update.setName(trimmed);
        storageFileMapper.updateById(update);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAll(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        S3Client client = s3ClientHolder.getClient();
        for (Long id : ids) {
            StorageFile record = storageFileMapper.selectById(id);
            if (record == null) {
                continue;
            }
            if (StringUtils.isNotBlank(record.getObjectKey()) && StringUtils.isNotBlank(record.getBucket())) {
                try {
                    client.deleteObject(DeleteObjectRequest.builder()
                            .bucket(record.getBucket())
                            .key(record.getObjectKey())
                            .build());
                } catch (S3Exception e) {
                    String detail = e.awsErrorDetails() != null ? e.awsErrorDetails().errorMessage() : e.getMessage();
                    log.error("从 S3 删除对象失败，bucket={}, key={}: {}", record.getBucket(), record.getObjectKey(), detail, e);
                    throw new BadRequestException("删除文件失败，请稍后重试");
                }
            }
            storageFileMapper.deleteById(id);
        }
    }

    @Override
    public void exportExcel(List<StorageFileVo> list, HttpServletResponse response) throws IOException {
        List<StorageFileExportVo> rows = new ArrayList<>();
        for (StorageFileVo item : list) {
            StorageFileExportVo vo = new StorageFileExportVo();
            vo.setName(item.getName());
            vo.setBucket(item.getBucket());
            vo.setType(item.getType());
            vo.setSizeText(item.getSizeText());
            vo.setVisibility(Boolean.TRUE.equals(item.getIsPublic()) ? "公开" : "私有");
            vo.setCreateBy(item.getCreateBy());
            vo.setCreateTime(item.getCreateTime());
            rows.add(vo);
        }
        ExcelUtil.exportExcel(rows, StorageFileExportVo.class, response);
    }

    @Override
    public void streamDownload(Long id, HttpServletResponse response) throws IOException {
        StorageFile record = storageFileMapper.selectById(id);
        if (record == null || StringUtils.isBlank(record.getObjectKey())) {
            throw new BadRequestException("文件不存在或已被删除");
        }
        S3Client client = s3ClientHolder.getClient();
        GetObjectRequest getRequest = GetObjectRequest.builder()
                .bucket(record.getBucket())
                .key(record.getObjectKey())
                .build();
        try (ResponseInputStream<GetObjectResponse> s3Stream = client.getObject(getRequest)) {
            String filename = formatDownloadName(record);
            String encodedName = URLEncoder.encode(filename, StandardCharsets.UTF_8).replaceAll("\\+", "%20");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType(StringUtils.isNotBlank(record.getMimeType())
                    ? record.getMimeType() : "application/octet-stream");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encodedName);
            response.setHeader("Access-Control-Expose-Headers", "Content-Disposition");
            if (record.getSize() != null && record.getSize() > 0) {
                response.setContentLengthLong(record.getSize());
            }
            s3Stream.transferTo(response.getOutputStream());
            response.flushBuffer();
        } catch (S3Exception e) {
            String detail = e.awsErrorDetails() != null ? e.awsErrorDetails().errorMessage() : e.getMessage();
            log.error("从 S3 下载对象失败，bucket={}, key={}: {}", record.getBucket(), record.getObjectKey(), detail, e);
            throw new BadRequestException("文件下载失败，请稍后重试");
        }
    }

    @Override
    public Map<String, Object> presignDownload(Long id) {
        StorageFile record = storageFileMapper.selectById(id);
        if (record == null || StringUtils.isBlank(record.getObjectKey())) {
            throw new BadRequestException("文件不存在或已被删除");
        }
        long expireSec = Math.max(30L, s3Properties.getPresignExpirationSeconds());
        GetObjectRequest getRequest = GetObjectRequest.builder()
                .bucket(record.getBucket())
                .key(record.getObjectKey())
                .build();
        PresignedGetObjectRequest presigned = s3ClientHolder.getPresigner().presignGetObject(
                GetObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofSeconds(expireSec))
                        .getObjectRequest(getRequest)
                        .build());
        Map<String, Object> result = new HashMap<>(3);
        result.put("url", presigned.url().toString());
        result.put("name", formatDownloadName(record));
        result.put("expiresIn", expireSec);
        return result;
    }

    private StorageFile doUpload(String rawFilename, String contentType, long size,
                                 InputStream inputStream, boolean isPublic, String directory) {
        String originalName = extractFileName(rawFilename);
        if (StringUtils.isBlank(originalName)) {
            throw new BadRequestException("文件名不能为空");
        }
        if (originalName.length() > MAX_NAME_LENGTH) {
            throw new BadRequestException("文件名最多 255 个字符");
        }

        String bucket = isPublic ? s3Properties.getPublicBucket() : s3Properties.getPrivateBucket();
        S3Client client = s3ClientHolder.getClient();
        ensureBucketExists(client, bucket);

        String suffix = FileUtil.getUploadExtension(originalName).toLowerCase(Locale.ROOT);
        String type = FileUtil.getFileType(suffix);
        String mimeType = StringUtils.isNotBlank(contentType) ? contentType : "application/octet-stream";
        String dateFolder = DateUtil.format(new Date(),
                StringUtils.isNotBlank(s3Properties.getTimeFormat()) ? s3Properties.getTimeFormat() : "yyyy-MM");
        String safeDir = sanitizeDirectory(directory);
        String storedName = StringUtils.isBlank(suffix) ? IdUtil.simpleUUID() : IdUtil.simpleUUID() + "." + suffix;
        String objectKey = StringUtils.isBlank(safeDir)
                ? dateFolder + "/" + storedName
                : safeDir + "/" + dateFolder + "/" + storedName;

        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(mimeType)
                .build();

        boolean uploaded = false;
        try {
            client.putObject(putRequest, RequestBody.fromInputStream(inputStream, size));
            uploaded = true;

            StorageFile entity = new StorageFile();
            entity.setName(originalName);
            entity.setBucket(bucket);
            entity.setSuffix(suffix);
            entity.setType(type);
            entity.setMimeType(mimeType);
            entity.setSize(size);
            entity.setObjectKey(objectKey);
            entity.setIsPublic(isPublic);
            entity.setUrl(isPublic ? s3ClientHolder.buildPublicUrl(bucket, objectKey) : null);
            storageFileMapper.insert(entity);
            return entity;
        } catch (S3Exception e) {
            String detail = e.awsErrorDetails() != null ? e.awsErrorDetails().errorMessage() : e.getMessage();
            log.error("上传对象至 S3 失败，bucket={}, key={}: {}", bucket, objectKey, detail, e);
            throw new BadRequestException("文件上传失败，请稍后重试");
        } catch (RuntimeException e) {
            if (uploaded) {
                try {
                    client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(objectKey).build());
                } catch (Exception cleanupError) {
                    log.warn("回滚清理 S3 孤儿对象失败: {}", objectKey, cleanupError);
                }
            }
            throw e;
        }
    }

    private void ensureBucketExists(S3Client client, String bucket) {
        try {
            client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
                log.info("已自动创建 S3 存储桶: {}", bucket);
            } else {
                String detail = e.awsErrorDetails() != null ? e.awsErrorDetails().errorMessage() : e.getMessage();
                log.error("访问 S3 存储桶 [{}] 失败: {}", bucket, detail, e);
                throw new BadRequestException("文件存储访问异常，请稍后重试");
            }
        }
    }

    private String extractFileName(String raw) {
        if (StringUtils.isBlank(raw)) {
            return "";
        }
        String normalized = raw.replace("\\", "/");
        int idx = normalized.lastIndexOf('/');
        return (idx >= 0 ? normalized.substring(idx + 1) : normalized).trim();
    }

    private String sanitizeDirectory(String directory) {
        if (StringUtils.isBlank(directory)) {
            return "";
        }
        String cleaned = directory.trim().replace("\\", "/");
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        if (cleaned.contains("..")) {
            throw new BadRequestException("非法的对象目录路径");
        }
        return cleaned;
    }

    private String formatDownloadName(StorageFile record) {
        String name = record.getName() == null ? "file" : record.getName().trim();
        String suffix = record.getSuffix() == null ? "" : record.getSuffix().trim();
        if (!suffix.isEmpty() && !name.toLowerCase(Locale.ROOT).endsWith("." + suffix.toLowerCase(Locale.ROOT))) {
            return name + "." + suffix;
        }
        return name;
    }
}
