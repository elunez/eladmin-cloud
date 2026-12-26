package vip.eladmin.common.config.properties;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * JWT 与在线会话公共配置（Gateway / Auth / 资源服务共享）
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

    /** Request Headers ：Authorization */
    private String header = "Authorization";

    /** 令牌前缀，配置为 Bearer，自动补尾随空格 */
    private String tokenStartWith = "Bearer";

    /** 必须使用至少 64 字节随机密钥的 Base64 编码（HS512 要求） */
    @NotBlank(message = "请配置 JWT_BASE64_SECRET")
    private String base64Secret;

    /** 令牌过期时间（毫秒），默认 4 小时 */
    private Long tokenValidityInSeconds = 14400000L;

    /** 在线用户 Redis 键片段 */
    private String onlineKey = "online_token:";

    /** 验证码 Redis 键前缀 */
    private String codeKey = "captcha_code:";

    /** token 续期检查阈值（毫秒），默认 30 分钟 */
    private Long detect = 1800000L;

    /** 续期时间（毫秒），默认 1 小时 */
    private Long renew = 3600000L;

    /**
     * 获取带尾随空格的令牌前缀
     */
    public String getTokenPrefix() {
        return tokenStartWith == null ? "Bearer " : tokenStartWith.trim() + " ";
    }
}
