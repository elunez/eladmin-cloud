package vip.eladmin.common.config.mybatis;

import cn.hutool.core.date.DateTime;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import vip.eladmin.common.utils.StringUtils;
import java.sql.Timestamp;

/**
 * MyBatis-Plus 公共审计字段自动填充处理器（自动提取当前认证用户名，非请求线程回退为 System）
 */
public class MyMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        Timestamp now = DateTime.now().toTimestamp();
        String username = resolveCurrentUsername();
        this.strictInsertFill(metaObject, "createTime", Timestamp.class, now);
        this.strictInsertFill(metaObject, "updateTime", Timestamp.class, now);
        this.strictInsertFill(metaObject, "createBy", String.class, username);
        this.strictInsertFill(metaObject, "updateBy", String.class, username);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        this.setFieldValByName("updateTime", DateTime.now().toTimestamp(), metaObject);
        this.setFieldValByName("updateBy", resolveCurrentUsername(), metaObject);
    }

    private String resolveCurrentUsername() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.isAuthenticated()
                    && !(authentication instanceof AnonymousAuthenticationToken)
                    && StringUtils.isNotBlank(authentication.getName())) {
                return authentication.getName();
            }
        } catch (Throwable ignored) {
            // 无 Security 上下文或定时任务线程回退 System
        }
        return "System";
    }
}
