package vip.eladmin.auth.service;

import cn.hutool.crypto.digest.DigestUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vip.eladmin.auth.config.LoginProperties;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.constant.SysConfigKeys;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 认证中心登录风控服务（纯 Redis + ConfigApi，与 eladmin-system 共享完全一致的 Redis 键规则）
 */
@Service
@RequiredArgsConstructor
public class AuthLoginSecurityService {

    private static final int DEFAULT_MAX_FAIL_COUNT = 5;
    private static final int DEFAULT_LOCK_MINUTES = 10;
    private static final int DEFAULT_RATE_LIMIT_PERIOD_SECONDS = 60;
    private static final String UNKNOWN_SOURCE = "unknown";

    private final ConfigApi configApi;
    private final RedisUtils redisUtils;
    private final LoginProperties loginProperties;

    public void checkCodeRateLimit(String sourceIp) {
        LoginProperties.RateLimit rateLimit = getRateLimitConfig();
        if (rateLimit.getCodeCount() <= 0) {
            return;
        }
        int period = rateLimit.getCodePeriod() > 0 ? rateLimit.getCodePeriod() : DEFAULT_RATE_LIMIT_PERIOD_SECONDS;
        String key = CacheKey.AUTH_CODE_RATE_LIMIT + normalizeSourceIp(sourceIp);
        Long incremented = redisUtils.increment(key);
        long count = incremented == null ? 1L : incremented;
        if (count == 1L || redisUtils.getExpire(key) < 0) {
            redisUtils.expire(key, period, TimeUnit.SECONDS);
        }
        if (count > rateLimit.getCodeCount()) {
            throw new BadRequestException(HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后再试");
        }
    }

    public void checkLoginFailRateLimit(String sourceIp) {
        LoginProperties.RateLimit rateLimit = getRateLimitConfig();
        if (rateLimit.getLoginFailCount() <= 0) {
            return;
        }
        long failCount = parseCount(redisUtils.get(CacheKey.AUTH_LOGIN_FAIL_RATE_LIMIT + normalizeSourceIp(sourceIp)));
        if (failCount >= rateLimit.getLoginFailCount()) {
            throw new BadRequestException(HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后再试");
        }
    }

    public void recordLoginSourceFailure(String sourceIp) {
        LoginProperties.RateLimit rateLimit = getRateLimitConfig();
        if (rateLimit.getLoginFailCount() <= 0) {
            return;
        }
        int period = rateLimit.getLoginFailPeriod() > 0
                ? rateLimit.getLoginFailPeriod() : DEFAULT_RATE_LIMIT_PERIOD_SECONDS;
        String key = CacheKey.AUTH_LOGIN_FAIL_RATE_LIMIT + normalizeSourceIp(sourceIp);
        Long incremented = redisUtils.increment(key);
        long count = incremented == null ? 1L : incremented;
        if (count == 1L || redisUtils.getExpire(key) < 0) {
            redisUtils.expire(key, period, TimeUnit.SECONDS);
        }
    }

    public void checkNotLocked(String username, String sourceIp) {
        if (getMaxFailCount() <= 0 || StringUtils.isBlank(username)) {
            return;
        }
        long ttlSeconds = redisUtils.getExpire(sourceLockKey(username, sourceIp));
        if (ttlSeconds >= 0) {
            long remainingMinutes = Math.max(1L, (ttlSeconds + 59L) / 60L);
            throw new BadRequestException(HttpStatus.TOO_MANY_REQUESTS,
                    "登录尝试过于频繁，请 " + remainingMinutes + " 分钟后再试");
        }
    }

    public String recordLoginFailure(String username, String sourceIp) {
        int maxFailCount = getMaxFailCount();
        if (maxFailCount <= 0 || StringUtils.isBlank(username)) {
            return "登录密码错误";
        }
        int lockMinutes = getLockMinutes();
        String failKey = sourceFailKey(username, sourceIp);
        Long incremented = redisUtils.increment(failKey);
        long failCount = incremented == null ? 1L : incremented;
        redisUtils.expire(failKey, lockMinutes, TimeUnit.MINUTES);

        if (failCount >= maxFailCount) {
            redisUtils.set(sourceLockKey(username, sourceIp), "1", lockMinutes, TimeUnit.MINUTES);
            redisUtils.del(failKey);
            return "当前来源连续登录失败已达上限（" + maxFailCount + " 次），已临时限制 " + lockMinutes + " 分钟";
        }
        return "登录密码错误，当前来源还可尝试 " + (maxFailCount - failCount) + " 次";
    }

    public void clearLoginFailure(String username, String sourceIp) {
        if (StringUtils.isBlank(username)) {
            return;
        }
        redisUtils.del(sourceFailKey(username, sourceIp), sourceLockKey(username, sourceIp));
    }

    private String sourceFailKey(String username, String sourceIp) {
        return CacheKey.LOGIN_SOURCE_FAIL_COUNT + DigestUtil.sha256Hex(normalizeUsername(username))
                + ":" + normalizeSourceIp(sourceIp);
    }

    private String sourceLockKey(String username, String sourceIp) {
        return CacheKey.LOGIN_SOURCE_LOCK + DigestUtil.sha256Hex(normalizeUsername(username))
                + ":" + normalizeSourceIp(sourceIp);
    }

    private LoginProperties.RateLimit getRateLimitConfig() {
        return loginProperties.getRateLimit() == null ? new LoginProperties.RateLimit() : loginProperties.getRateLimit();
    }

    private int getMaxFailCount() {
        return Math.max(configApi.getInt(SysConfigKeys.ACCOUNT_LOGIN_MAX_FAIL_COUNT, DEFAULT_MAX_FAIL_COUNT), 0);
    }

    private int getLockMinutes() {
        int configured = configApi.getInt(SysConfigKeys.ACCOUNT_LOGIN_LOCK_MINUTES, DEFAULT_LOCK_MINUTES);
        return configured > 0 ? configured : DEFAULT_LOCK_MINUTES;
    }

    private static long parseCount(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number num) {
            return num.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeSourceIp(String sourceIp) {
        if (StringUtils.isBlank(sourceIp)) {
            return UNKNOWN_SOURCE;
        }
        String trimmed = sourceIp.trim().toLowerCase(Locale.ROOT);
        StringBuilder safe = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if ((ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || ch == '.' || ch == ':' || ch == '-' || ch == '_') {
                safe.append(ch);
            } else {
                safe.append('_');
            }
        }
        return safe.length() == 0 ? UNKNOWN_SOURCE : safe.toString();
    }
}
