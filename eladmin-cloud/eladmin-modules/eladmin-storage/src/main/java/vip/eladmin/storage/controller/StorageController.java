package vip.eladmin.storage.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vip.eladmin.common.annotation.Log;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.storage.model.query.StorageFileQueryCriteria;
import vip.eladmin.storage.model.req.StorageFileUpdateReq;
import vip.eladmin.storage.model.resp.StorageFileVo;
import vip.eladmin.storage.service.StorageFileService;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * S3 对象存储管理接口（网关对外路径：/api/storage/**）
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/storage")
@Tag(name = "存储：S3 对象存储管理")
public class StorageController {

    private final StorageFileService storageFileService;

    @GetMapping
    @Operation(summary = "分页查询文件列表")
    @PreAuthorize("@el.check('storage:list')")
    public ResponseEntity<PageResult<StorageFileVo>> queryFiles(StorageFileQueryCriteria criteria) {
        int current = criteria.getPage() == null ? 1 : Math.max(1, criteria.getPage());
        int size = criteria.getSize() == null ? 10 : Math.max(1, Math.min(1000, criteria.getSize()));
        Page<Object> page = new Page<>(current, size);
        return ResponseEntity.ok(storageFileService.queryAll(criteria, page));
    }

    @GetMapping("/download")
    @Operation(summary = "导出文件列表 Excel")
    @PreAuthorize("@el.check('storage:list')")
    public void exportFiles(HttpServletResponse response, StorageFileQueryCriteria criteria) throws IOException {
        storageFileService.exportExcel(storageFileService.queryAll(criteria), response);
    }

    @Log("上传对象存储文件")
    @PostMapping
    @Operation(summary = "上传文件至 S3 对象存储")
    @PreAuthorize("@el.check('storage:add')")
    public ResponseEntity<StorageFileVo> uploadFile(@RequestParam("file") MultipartFile file,
                                                    @RequestParam(value = "isPublic", defaultValue = "false") boolean isPublic,
                                                    @RequestParam(value = "directory", required = false) String directory) {
        return new ResponseEntity<>(storageFileService.upload(file, isPublic, directory), HttpStatus.CREATED);
    }

    @Log("上传公开图片")
    @PostMapping("/pictures")
    @Operation(summary = "上传富文本/公开图片至 S3 公开存储桶")
    public ResponseEntity<StorageFileVo> uploadPicture(@RequestParam("file") MultipartFile file) {
        return new ResponseEntity<>(storageFileService.uploadPicture(file), HttpStatus.CREATED);
    }

    @Log("修改文件名称")
    @PutMapping
    @Operation(summary = "修改文件显示名称")
    @PreAuthorize("@el.check('storage:edit')")
    public ResponseEntity<Object> updateFile(@Validated @RequestBody StorageFileUpdateReq req) {
        storageFileService.updateName(req);
        return new ResponseEntity<>(HttpStatus.NO_CONTENT);
    }

    @Log("删除对象存储文件")
    @DeleteMapping
    @Operation(summary = "批量删除文件与 S3 对象")
    @PreAuthorize("@el.check('storage:del')")
    public ResponseEntity<Object> deleteFiles(@RequestBody List<Long> ids) {
        storageFileService.deleteAll(ids);
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @Log("下载对象存储文件")
    @GetMapping("/file/{id}")
    @Operation(summary = "流式下载文件")
    @PreAuthorize("@el.check('storage:list')")
    public void downloadFile(@PathVariable("id") Long id, HttpServletResponse response) throws IOException {
        storageFileService.streamDownload(id, response);
    }

    @GetMapping("/presign/{id}")
    @Operation(summary = "获取临时预签名下载链接")
    @PreAuthorize("@el.check('storage:list')")
    public ResponseEntity<Map<String, Object>> presignDownload(@PathVariable("id") Long id) {
        return ResponseEntity.ok(storageFileService.presignDownload(id));
    }
}
