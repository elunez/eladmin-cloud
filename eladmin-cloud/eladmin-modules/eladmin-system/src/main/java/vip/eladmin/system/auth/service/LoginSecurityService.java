package vip.eladmin.system.auth.service;

import cn.hutool.crypto.digest.DigestUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.constant.SysConfigKeys;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.model.entity.User;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 登录安全状态查询与人工解锁服务（共享 Redis 键空间与 eladmin-auth 完全对齐）
 */
@Service
@RequiredArgsConstructor
public class LoginSecurityService {

    private static final int DEFAULT_MAX_FAIL_COUNT = 5;

    private final ConfigApi configApi;
    private final RedisUtils redisUtils;
    private final UserMapper userMapper;

    public boolean isLocked(String username) {
        if (getMaxFailCount() <= 0 || StringUtils.isBlank(username)) {
            return false;
        }
        String trimmed = username.trim();
        String normalized = normalizeUsername(trimmed);
        if (hasActiveSourceLock(accountHash(normalized))) {
            return true;
        }
        BasicAccount account = resolveBasicAccount(trimmed);
        if (account != null) {
            String canonical = normalizeUsername(account.username);
            if (!canonical.equals(normalized) && hasActiveSourceLock(accountHash(canonical))) {
                return true;
            }
            return getLegacyLockTtl(account.id, account.username) >= 0;
        }
        return redisUtils.getExpire(CacheKey.LOGIN_LOCK + normalized) >= 0;
    }

    public void unlock(String username) {
        if (StringUtils.isBlank(username)) {
            throw new BadRequestException("用户名不能为空");
        }
        String trimmed = username.trim();
        String normalized = normalizeUsername(trimmed);
        BasicAccount account = resolveBasicAccount(trimmed);

        Set<String> keysToDelete = new LinkedHashSet<>();
        collectSourceKeys(keysToDelete, accountHash(normalized));
        boolean hasLegacyUsernameLock = redisUtils.getExpire(CacheKey.LOGIN_LOCK + normalized) >= 0;

        if (account == null) {
            if (keysToDelete.isEmpty() && !hasLegacyUsernameLock) {
                throw new BadRequestException("用户不存在");
            }
            keysToDelete.add(CacheKey.LOGIN_FAIL_COUNT + normalized);
            keysToDelete.add(CacheKey.LOGIN_LOCK + normalized);
            redisUtils.del(keysToDelete.toArray(new String[0]));
            return;
        }

        String canonical = normalizeUsername(account.username);
        if (!canonical.equals(normalized)) {
            collectSourceKeys(keysToDelete, accountHash(canonical));
            keysToDelete.add(CacheKey.LOGIN_FAIL_COUNT + canonical);
            keysToDelete.add(CacheKey.LOGIN_LOCK + canonical);
        }
        keysToDelete.add(CacheKey.LOGIN_FAIL_COUNT_BY_ID + account.id);
        keysToDelete.add(CacheKey.LOGIN_LOCK_BY_ID + account.id);
        keysToDelete.add(CacheKey.LOGIN_FAIL_COUNT + normalized);
        keysToDelete.add(CacheKey.LOGIN_LOCK + normalized);
        redisUtils.del(keysToDelete.toArray(new String[0]));
    }

    private boolean hasActiveSourceLock(String accountHash) {
        List<String> lockKeys = redisUtils.scan(CacheKey.LOGIN_SOURCE_LOCK + accountHash + ":*");
        return lockKeys != null && !lockKeys.isEmpty();
    }

    private void collectSourceKeys(Set<String> target, String accountHash) {
        List<String> lockKeys = redisUtils.scan(CacheKey.LOGIN_SOURCE_LOCK + accountHash + ":*");
        if (lockKeys != null) {
            target.addAll(lockKeys);
        }
        List<String> failKeys = redisUtils.scan(CacheKey.LOGIN_SOURCE_FAIL_COUNT + accountHash + ":*");
        if (failKeys != null) {
            target.addAll(failKeys);
        }
    }

    private BasicAccount resolveBasicAccount(String trimmedUsername) {
        User user = userMapper.findBasicByUsername(trimmedUsername);
        if (user == null || user.getId() == null || StringUtils.isBlank(user.getUsername())) {
            return null;
        }
        if (!normalizeUsername(user.getUsername()).equals(normalizeUsername(trimmedUsername))) {
            return null;
        }
        return new BasicAccount(user.getId(), user.getUsername());
    }

    private long getLegacyLockTtl(Long userId, String username) {
        long ttl = redisUtils.getExpire(CacheKey.LOGIN_LOCK_BY_ID + userId);
        if (ttl >= 0 || StringUtils.isBlank(username)) {
            return ttl;
        }
        return redisUtils.getExpire(CacheKey.LOGIN_LOCK + normalizeUsername(username));
    }

    private int getMaxFailCount() {
        return Math.max(configApi.getInt(SysConfigKeys.ACCOUNT_LOGIN_MAX_FAIL_COUNT, DEFAULT_MAX_FAIL_COUNT), 0);
    }

    private static String accountHash(String normalizedUsername) {
        return DigestUtil.sha256Hex(normalizedUsername);
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private record BasicAccount(Long id, String username) {
    }
}
