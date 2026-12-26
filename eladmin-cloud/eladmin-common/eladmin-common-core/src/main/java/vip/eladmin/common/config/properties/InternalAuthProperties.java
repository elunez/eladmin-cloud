package vip.eladmin.common.config.properties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import vip.eladmin.common.utils.StringUtils;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 网关与微服务内部调用鉴权配置
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "eladmin.security")
public class InternalAuthProperties {

    /**
     * 网关与服务间内部调用共享密钥（生产环境必须通过环境变量 INTERNAL_AUTH_SECRET 注入高熵随机串）
     */
    @NotBlank(message = "请配置 INTERNAL_AUTH_SECRET")
    @Size(min = 32, message = "内部鉴权密钥至少 32 个字符")
    private String internalSecret;

    /**
     * 是否允许绕过网关直接携带 Bearer Token 访问下游微服务（开发环境可按需开启调试，生产环境建议关闭）
     */
    private boolean allowDirectToken;

    /**
     * 常量时间校验内部密钥，防止时序攻击
     */
    public boolean matchesSecret(String candidate) {
        if (StringUtils.isBlank(internalSecret) || StringUtils.isBlank(candidate)) {
            return false;
        }
        return MessageDigest.isEqual(
                internalSecret.getBytes(StandardCharsets.UTF_8),
                candidate.getBytes(StandardCharsets.UTF_8)
        );
    }
}
