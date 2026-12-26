package vip.eladmin.gen.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.gen.model.dto.PreviewFileDto;
import vip.eladmin.gen.model.entity.ColumnInfo;
import vip.eladmin.gen.model.entity.GenConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GeneratorPathsTest {

    @Test
    void shouldUseModuleLeafAndRejectInvalidPaths() {
        assertEquals("system", GeneratorPaths.servicePrefix("eladmin-modules/eladmin-system"));
        assertEquals("storage", GeneratorPaths.servicePrefix("eladmin-modules\\eladmin-storage"));
        assertEquals("biz", GeneratorPaths.servicePrefix("biz"));
        assertThrows(BadRequestException.class, () -> GeneratorPaths.servicePrefix("../eladmin-system"));
    }

    @Test
    void previewAndDownloadShouldMatchCloudLayout(@TempDir Path output) throws IOException {
        GenConfig config = new GenConfig("sample_record");
        config.setModuleName("eladmin-system");
        config.setPack("vip.eladmin.generated");
        config.setAuthor("ELADMIN");
        config.setPath("sample");
        config.setApiAlias("示例");
        GeneratorPaths.normalizeSystemModule(config);
        ColumnInfo id = new ColumnInfo();
        id.setColumnName("id");
        id.setColumnType("bigint");
        id.setExtra("auto_increment");
        id.setKeyType("PRI");
        ColumnInfo name = new ColumnInfo();
        name.setColumnName("name");
        name.setColumnType("varchar");
        List<ColumnInfo> columns = Arrays.asList(id, name);
        List<PreviewFileDto> preview = GenUtil.preview(columns, config);
        GenUtil.download(columns, config, output);
        for (PreviewFileDto file : preview) {
            assertEquals(file.getContent(), Files.readString(output.resolve(file.getPath())), file.getPath());
        }
        Path controller = output.resolve("eladmin-cloud/eladmin-modules/eladmin-system/src/main/java/"
                + "vip/eladmin/system/controller/SampleRecordController.java");
        assertTrue(Files.readString(controller).contains("/system/sampleRecord"));
        assertTrue(Files.readString(output.resolve("eladmin-web/src/api/sampleRecord.js"))
                .contains("api/system/sampleRecord"));
        assertTrue(Files.readString(output.resolve("sql/sampleRecord_menu.sql")).contains("SET @parent_id = NULL;"));
    }
}
