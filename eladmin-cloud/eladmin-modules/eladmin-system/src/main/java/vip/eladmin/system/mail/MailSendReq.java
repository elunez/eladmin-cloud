package vip.eladmin.system.mail;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import java.util.List;

/**
 * 邮件发送请求参数
 */
@Data
public class MailSendReq {

    @NotEmpty(message = "收件人不能为空")
    @Schema(description = "收件人邮箱列表")
    private List<String> tos;

    @NotBlank(message = "邮件主题不能为空")
    @Schema(description = "邮件主题")
    private String subject;

    @NotBlank(message = "邮件正文不能为空")
    @Schema(description = "邮件正文（支持 HTML）")
    private String content;
}
