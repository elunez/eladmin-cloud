package vip.eladmin.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 登录安全与单点登录配置
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "login")
public class LoginProperties {

    /** 是否限制单用户登录 */
    private boolean singleLogin = false;

    /** 登录与验证码来源 IP 频控配置（次数设为 0 表示关闭） */
    private RateLimit rateLimit = new RateLimit();

    @Data
    public static class RateLimit {
        private int codePeriod = 60;
        private int codeCount = 120;
        private int loginFailPeriod = 60;
        private int loginFailCount = 30;
    }
}
