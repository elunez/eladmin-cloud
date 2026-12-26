package vip.eladmin.storage.model.query;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import java.sql.Timestamp;
import java.util.List;

/**
 * 对象存储查询条件
 */
@Data
public class StorageFileQueryCriteria {

    @Schema(description = "模糊搜索文件名/类型/操作人")
    private String blurry;

    @Schema(description = "存储桶过滤")
    private String bucket;

    @Schema(description = "创建时间区间")
    private List<Timestamp> createTime;

    @Schema(description = "页码", example = "1")
    private Integer page = 1;

    @Schema(description = "每页数据量", example = "10")
    private Integer size = 10;
}
