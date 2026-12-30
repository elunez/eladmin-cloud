package vip.eladmin.system.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vip.eladmin.common.annotation.Log;
import vip.eladmin.common.model.MailMessage;
import vip.eladmin.system.mail.MailSendReq;
import vip.eladmin.system.mail.SystemMailService;
import java.util.Map;

/**
 * 系统邮件工具接口（SMTP 参数已托管至 Nacos，页面仅保留配置状态展示与测试发信）
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/system/email")
@Tag(name = "系统：邮件发送管理")
public class EmailController {

    private final SystemMailService systemMailService;

    @GetMapping("/status")
    @Operation(summary = "查询邮件服务 Nacos 配置状态")
    @PreAuthorize("@el.check('email:manage')")
    public ResponseEntity<Map<String, Object>> getStatus() {
        return ResponseEntity.ok(systemMailService.getStatus());
    }

    @Log(value = "发送邮件", excludeParams = {"content"})
    @PostMapping
    @Operation(summary = "发送测试邮件")
    @PreAuthorize("@el.check('email:manage')")
    public ResponseEntity<Object> sendEmail(@Validated @RequestBody MailSendReq req) {
        MailMessage message = new MailMessage(req.getTos(), req.getSubject(), req.getContent());
        systemMailService.send(message);
        return new ResponseEntity<>(HttpStatus.OK);
    }
}
