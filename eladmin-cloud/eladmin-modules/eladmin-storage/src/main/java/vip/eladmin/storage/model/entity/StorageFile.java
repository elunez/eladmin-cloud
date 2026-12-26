package vip.eladmin.storage.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import vip.eladmin.common.base.BaseEntity;
import java.io.Serializable;

/**
 * S3 对象存储文件记录实体
 */
@Data
@EqualsAndHashCode(callSuper = false)
@TableName("storage_file")
public class StorageFile extends BaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "storage_id", type = IdType.AUTO)
    @Schema(description = "ID")
    private Long id;

    @Schema(description = "文件原始展示名")
    private String name;

    @Schema(description = "所属存储桶")
    private String bucket;

    @Schema(description = "文件后缀")
    private String suffix;

    @Schema(description = "文件分类")
    private String type;

    @Schema(description = "MIME 类型")
    private String mimeType;

    @Schema(description = "文件大小（字节）")
    private Long size;

    @Schema(description = "对象存储键")
    private String objectKey;

    @Schema(description = "公开访问地址")
    private String url;

    @Schema(description = "是否公开访问")
    private Boolean isPublic;
}
