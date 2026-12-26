package vip.eladmin.api.system.client;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;
import vip.eladmin.api.system.dto.AuthUserDetailDto;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.common.model.LogRecordEvent;
import vip.eladmin.common.model.LoginLogEvent;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.model.MailMessage;

/**
 * 系统核心服务内部声明式 HTTP 客户端（基于 Spring 7 @HttpExchange + RestClient）
 */
@HttpExchange("/system/internal")
public interface SystemInternalClient {

    /**
     * 供认证服务登录校验加载用户完整凭据与权限
     */
    @GetExchange("/users/login/{username}")
    AuthUserDetailDto getLoginUserDetail(@PathVariable("username") String username);

    /**
     * 按用户名查询登录用户上下文
     */
    @GetExchange("/users/by-username/{username}")
    LoginUser getUserByUsername(@PathVariable("username") String username);

    /**
     * 按用户 ID 查询基础用户上下文
     */
    @GetExchange("/users/by-id/{userId}")
    LoginUser getUserById(@PathVariable("userId") Long userId);

    /**
     * 查询系统参数配置键值
     */
    @GetExchange("/configs/value")
    String getConfigValue(@RequestParam("configKey") String configKey);

    /**
     * 解析指定用户在某操作权限下的数据范围
     */
    @GetExchange("/data-scope")
    ActionDataScope resolveDataScope(@RequestParam("username") String username,
                                     @RequestParam("permission") String permission);

    /**
     * 异步上报操作日志
     */
    @PostExchange("/logs/operation")
    void saveOperationLog(@RequestBody LogRecordEvent event);

    /**
     * 异步上报登录日志
     */
    @PostExchange("/logs/login")
    void saveLoginLog(@RequestBody LoginLogEvent event);

    /**
     * 发送系统邮件（SMTP 配置托管于 Nacos）
     */
    @PostExchange("/mail/send")
    void sendMail(@RequestBody MailMessage message);
}
