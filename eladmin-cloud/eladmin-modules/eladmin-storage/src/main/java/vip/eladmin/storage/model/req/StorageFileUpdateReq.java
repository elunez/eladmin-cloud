package vip.eladmin.storage.model.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 修改对象存储展示名请求
 */
@Data
public class StorageFileUpdateReq {

    @NotNull(message = "文件 ID 不能为空")
    @Schema(description = "文件 ID")
    private Long id;

    @NotBlank(message = "文件名不能为空")
    @Schema(description = "文件名称")
    private String name;
}
