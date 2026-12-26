package vip.eladmin.common.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import vip.eladmin.common.exception.BadRequestException;
import java.nio.charset.StandardCharsets;

/**
 * 在 BCrypt 运算前按 UTF-8 字节数检查密码长度上限（72 字节）
 */
public class BoundedBCryptPasswordEncoder implements PasswordEncoder {

    private static final int MAX_PASSWORD_BYTES = 72;
    private final BCryptPasswordEncoder delegate = new BCryptPasswordEncoder();

    @Override
    public String encode(CharSequence rawPassword) {
        if (exceedsLimit(rawPassword)) {
            throw new BadRequestException("密码长度不能超过 72 字节");
        }
        return delegate.encode(rawPassword);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        return !exceedsLimit(rawPassword) && delegate.matches(rawPassword, encodedPassword);
    }

    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return delegate.upgradeEncoding(encodedPassword);
    }

    private boolean exceedsLimit(CharSequence rawPassword) {
        return rawPassword != null && (rawPassword.length() > MAX_PASSWORD_BYTES
                || rawPassword.toString().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES);
    }
}
