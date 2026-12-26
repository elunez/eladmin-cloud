package vip.eladmin.storage.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import vip.eladmin.common.api.StorageApi;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.storage.model.entity.StorageFile;
import vip.eladmin.storage.model.query.StorageFileQueryCriteria;
import vip.eladmin.storage.model.req.StorageFileUpdateReq;
import vip.eladmin.storage.model.resp.StorageFileVo;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * S3 对象存储服务接口
 */
public interface StorageFileService extends IService<StorageFile>, StorageApi {

    PageResult<StorageFileVo> queryAll(StorageFileQueryCriteria criteria, Page<Object> page);

    List<StorageFileVo> queryAll(StorageFileQueryCriteria criteria);

    StorageFileVo upload(MultipartFile file, boolean isPublic, String directory);

    StorageFileVo uploadPicture(MultipartFile file);

    void updateName(StorageFileUpdateReq req);

    void deleteAll(List<Long> ids);

    void exportExcel(List<StorageFileVo> list, HttpServletResponse response) throws IOException;

    void streamDownload(Long id, HttpServletResponse response) throws IOException;

    Map<String, Object> presignDownload(Long id);
}
