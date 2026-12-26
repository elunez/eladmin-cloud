package vip.eladmin.storage.model.resp;

import lombok.Data;
import org.apache.fesod.sheet.annotation.ExcelIgnoreUnannotated;
import org.apache.fesod.sheet.annotation.ExcelProperty;
import java.sql.Timestamp;

/**
 * 对象存储 Excel 导出模型
 */
@Data
@ExcelIgnoreUnannotated
public class StorageFileExportVo {

    @ExcelProperty("文件名")
    private String name;

    @ExcelProperty("存储桶")
    private String bucket;

    @ExcelProperty("文件类型")
    private String type;

    @ExcelProperty("大小")
    private String sizeText;

    @ExcelProperty("访问级别")
    private String visibility;

    @ExcelProperty("操作人")
    private String createBy;

    @ExcelProperty("创建日期")
    private Timestamp createTime;
}
