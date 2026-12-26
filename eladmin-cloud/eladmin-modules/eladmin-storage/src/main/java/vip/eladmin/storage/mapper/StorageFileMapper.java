package vip.eladmin.storage.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import vip.eladmin.storage.model.entity.StorageFile;
import vip.eladmin.storage.model.query.StorageFileQueryCriteria;
import java.util.List;

/**
 * 对象存储 Mapper
 */
@Mapper
public interface StorageFileMapper extends BaseMapper<StorageFile> {

    IPage<StorageFile> findAll(@Param("criteria") StorageFileQueryCriteria criteria, Page<Object> page);

    List<StorageFile> findAll(@Param("criteria") StorageFileQueryCriteria criteria);

    StorageFile findByObjectKey(@Param("objectKey") String objectKey);
}
