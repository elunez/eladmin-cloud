package vip.eladmin.auth.config;

import com.wf.captcha.ArithmeticCaptcha;
import com.wf.captcha.ChineseCaptcha;
import com.wf.captcha.ChineseGifCaptcha;
import com.wf.captcha.GifCaptcha;
import com.wf.captcha.SpecCaptcha;
import com.wf.captcha.base.Captcha;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.utils.StringUtils;
import java.awt.Font;
import java.security.SecureRandom;

/**
 * 登录图形验证码配置
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "login.code")
public class CaptchaConfig {

    private static final int MIN_TEXT_CAPTCHA_LENGTH = 4;

    private LoginCodeEnum codeType = LoginCodeEnum.SPEC;
    private Long expiration = 2L;
    private int length = 4;
    private int width = 111;
    private int height = 36;
    private String fontName;
    private int fontSize = 25;

    public Captcha getCaptcha(LoginCodeEnum targetType) {
        LoginCodeEnum resolvedType = targetType != null
                ? targetType
                : (this.codeType != null ? this.codeType : LoginCodeEnum.SPEC);
        int textLength = Math.max(length, MIN_TEXT_CAPTCHA_LENGTH);
        Captcha captcha;
        switch (resolvedType) {
            case ARITHMETIC:
                captcha = new FixedArithmeticCaptcha(width, height);
                captcha.setLen(Math.max(length, 2));
                break;
            case CHINESE:
                captcha = new ChineseCaptcha(width, height);
                captcha.setLen(textLength);
                break;
            case CHINESE_GIF:
                captcha = new ChineseGifCaptcha(width, height);
                captcha.setLen(textLength);
                break;
            case GIF:
                captcha = new GifCaptcha(width, height);
                captcha.setLen(textLength);
                break;
            case SPEC:
                captcha = new SpecCaptcha(width, height);
                captcha.setLen(textLength);
                captcha.setCharType(Captcha.TYPE_ONLY_CHAR);
                break;
            default:
                throw new BadRequestException("验证码配置信息错误");
        }
        if (StringUtils.isNotBlank(fontName)) {
            captcha.setFont(new Font(fontName, Font.PLAIN, fontSize));
        }
        return captcha;
    }

    static class FixedArithmeticCaptcha extends ArithmeticCaptcha {

        private static final SecureRandom SECURE_RANDOM = new SecureRandom();
        private static final int MIN_OPERAND = 10;
        private static final int OPERAND_BOUND = 90;

        FixedArithmeticCaptcha(int width, int height) {
            super(width, height);
        }

        @Override
        protected char[] alphas() {
            int n1 = MIN_OPERAND + SECURE_RANDOM.nextInt(OPERAND_BOUND);
            int n2 = MIN_OPERAND + SECURE_RANDOM.nextInt(OPERAND_BOUND);
            boolean addition = SECURE_RANDOM.nextBoolean();
            int res = addition ? (n1 + n2) : (n1 - n2);
            char optChar = addition ? '+' : '-';
            this.setArithmeticString(String.format("%d%c%d=?", n1, optChar, n2));
            this.chars = String.valueOf(res);
            return chars.toCharArray();
        }
    }
}
