package vip.eladmin.system.mail;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import vip.eladmin.common.api.MailApi;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.MailMessage;
import vip.eladmin.common.utils.StringUtils;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 基于 Nacos 托管 spring.mail.* 配置的系统邮件发送服务（无 tool_email_config 数据库表）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemMailService implements MailApi {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    @Value("${spring.mail.host:}")
    private String mailHost;

    @Value("${spring.mail.port:465}")
    private int mailPort;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${eladmin.mail.from:}")
    private String mailFrom;

    @Value("${eladmin.mail.from-name:ELADMIN Cloud}")
    private String mailFromName;

    /**
     * 查询当前 Nacos 托管的邮件服务配置状态（脱敏，不返回密码）
     */
    public Map<String, Object> getStatus() {
        Map<String, Object> status = new HashMap<>(4);
        boolean configured = isConfigured();
        status.put("configured", configured);
        status.put("host", configured ? mailHost : "");
        status.put("port", mailPort);
        status.put("from", configured ? resolveFromAddress() : "");
        return status;
    }

    public boolean isConfigured() {
        return mailSenderProvider.getIfAvailable() != null
                && StringUtils.isNotBlank(mailHost)
                && StringUtils.isNotBlank(resolveFromAddress());
    }

    @Override
    public void send(MailMessage message) {
        if (message == null || message.getTos() == null || message.getTos().isEmpty()) {
            throw new BadRequestException("收件人邮箱不能为空");
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null || !isConfigured()) {
            log.warn("邮件服务尚未配置（请检查 Nacos 中的 spring.mail.* 与 eladmin.mail.from 配置）");
            throw new BadRequestException("邮件服务尚未配置，请联系管理员");
        }
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
            String fromAddress = resolveFromAddress();
            if (StringUtils.isNotBlank(mailFromName)) {
                helper.setFrom(new InternetAddress(fromAddress, mailFromName, StandardCharsets.UTF_8.name()));
            } else {
                helper.setFrom(fromAddress);
            }
            helper.setTo(message.getTos().toArray(new String[0]));
            helper.setSubject(message.getSubject());
            helper.setText(message.getContent(), true);
            mailSender.send(mimeMessage);
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            log.error("发送邮件失败: {}", e.getMessage(), e);
            throw new BadRequestException("邮件发送失败，请稍后重试");
        }
    }

    private String resolveFromAddress() {
        return StringUtils.isNotBlank(mailFrom) ? mailFrom.trim() : (mailUsername == null ? "" : mailUsername.trim());
    }
}
