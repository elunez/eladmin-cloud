package vip.eladmin.system.controller;

import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vip.eladmin.api.system.dto.AuthUserDetailDto;
import vip.eladmin.common.annotation.InnerAuth;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.api.MailApi;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.common.model.LogRecordEvent;
import vip.eladmin.common.model.LoginLogEvent;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.model.MailMessage;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.listener.LogRecordListener;
import vip.eladmin.system.listener.LoginLogListener;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.service.AuthorizationService;
import vip.eladmin.system.service.UserService;

/**
 * 系统核心服务内部 RPC 端点（仅允许携带合法 X-Internal-Token 的服务间调用访问，网关层屏蔽外部请求）
 */
@Hidden
@InnerAuth
@RestController
@RequiredArgsConstructor
@RequestMapping("/system/internal")
public class InternalSystemController {

    private final UserService userService;
    private final UserApi userApi;
    private final ConfigApi configApi;
    private final AuthorizationService authorizationService;
    private final LogRecordListener logRecordListener;
    private final LoginLogListener loginLogListener;
    private final MailApi mailApi;

    @GetMapping("/users/login/{username}")
    public AuthUserDetailDto getLoginUserDetail(@PathVariable("username") String username) {
        return userService.getLoginData(username);
    }

    @GetMapping("/users/by-username/{username}")
    public LoginUser getUserByUsername(@PathVariable("username") String username) {
        return userApi.getByUsername(username);
    }

    @GetMapping("/users/by-id/{userId}")
    public LoginUser getUserById(@PathVariable("userId") Long userId) {
        return userApi.getById(userId);
    }

    @GetMapping("/configs/value")
    public String getConfigValue(@RequestParam("configKey") String configKey) {
        return configApi.getValue(configKey);
    }

    @GetMapping("/data-scope")
    public ActionDataScope resolveDataScope(@RequestParam("username") String username,
                                            @RequestParam("permission") String permission) {
        if (StringUtils.isBlank(username) || StringUtils.isBlank(permission)) {
            return ActionDataScope.denied(permission, null);
        }
        User operator = userService.findByName(username);
        if (operator == null) {
            return ActionDataScope.denied(permission, null);
        }
        return authorizationService.resolveScope(operator, permission);
    }

    /** 供 Quartz 验证服务发现和内部鉴权，不写入业务数据。 */
    @PostMapping("/tasks/ping")
    public void pingTask() {
    }

    @PostMapping("/logs/operation")
    public void saveOperationLog(@RequestBody LogRecordEvent event) {
        logRecordListener.onLogRecord(event);
    }

    @PostMapping("/logs/login")
    public void saveLoginLog(@RequestBody LoginLogEvent event) {
        loginLogListener.onLoginLog(event);
    }

    @PostMapping("/mail/send")
    public void sendMail(@RequestBody MailMessage message) {
        mailApi.send(message);
    }
}
