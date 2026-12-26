package vip.eladmin.storage.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import vip.eladmin.common.utils.FileUtil;
import vip.eladmin.storage.model.entity.StorageFile;
import java.io.Serializable;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/**
 * 对象存储响应视图
 */
@Data
public class StorageFileVo implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private String name;
    private String bucket;
    private String suffix;
    private String type;
    private String mimeType;
    private Long size;
    @Schema(description = "格式化文件大小")
    private String sizeText;
    private String objectKey;
    private String url;
    private Boolean isPublic;
    private String createBy;
    private Timestamp createTime;

    public static StorageFileVo from(StorageFile entity) {
        if (entity == null) {
            return null;
        }
        StorageFileVo vo = new StorageFileVo();
        vo.setId(entity.getId());
        vo.setName(entity.getName());
        vo.setBucket(entity.getBucket());
        vo.setSuffix(entity.getSuffix());
        vo.setType(entity.getType());
        vo.setMimeType(entity.getMimeType());
        vo.setSize(entity.getSize());
        vo.setSizeText(entity.getSize() == null ? "0B" : FileUtil.getSize(entity.getSize()));
        vo.setObjectKey(entity.getObjectKey());
        vo.setUrl(entity.getUrl());
        vo.setIsPublic(entity.getIsPublic());
        vo.setCreateBy(entity.getCreateBy());
        vo.setCreateTime(entity.getCreateTime());
        return vo;
    }

    public static List<StorageFileVo> fromList(List<StorageFile> list) {
        List<StorageFileVo> result = new ArrayList<>();
        if (list != null) {
            for (StorageFile item : list) {
                result.add(from(item));
            }
        }
        return result;
    }
}
