package vip.eladmin.common.security;

import cn.hutool.core.util.RandomUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import java.util.Locale;

/**
 * 跨微服务共享的登录用户上下文缓存管理器（只存储 common-core 的 LoginUser，彻底避免跨服务类路径反序列化冲突）
 */
public class UserContextCache {

    private final RedisUtils redisUtils;

    @Value("${login.user-cache.idle-time:21600}")
    private long idleTime = 21600L;

    public UserContextCache(RedisUtils redisUtils) {
        this.redisUtils = redisUtils;
    }

    /**
     * 归一化用户名缓存键（去首尾空白并按 Locale.ROOT 转小写，防范重音/大小写别名缓存穿透）
     */
    public static String normalizeUsernameKey(String userName) {
        if (StringUtils.isBlank(userName)) {
            return null;
        }
        return userName.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 读取缓存中的 LoginUser，并严格校验规范用户名与权限版本号
     */
    public LoginUser get(String userName) {
        String cacheUserName = normalizeUsernameKey(userName);
        if (cacheUserName == null) {
            return null;
        }
        LoginUser cached = redisUtils.get(SecurityConstants.USER_LOGIN_CACHE_PREFIX + cacheUserName, LoginUser.class);
        if (cached != null && cached.getUserId() != null
                && cacheUserName.equals(normalizeUsernameKey(cached.getUsername()))
                && cached.getAuthorizationRevision() == authorizationRevision(cached.getUserId())) {
            return cached;
        }
        return null;
    }

    /**
     * 同步写入 LoginUser 到共享 Redis（始终以规范用户名建键，带随机 TTL 抖动防止雪崩）
     */
    public void put(String userName, LoginUser loginUser) {
        if (loginUser == null) {
            return;
        }
        String canonical = StringUtils.isNotBlank(loginUser.getUsername()) ? loginUser.getUsername() : userName;
        String cacheUserName = normalizeUsernameKey(canonical);
        if (cacheUserName != null) {
            long ttl = Math.max(60L, idleTime) + RandomUtil.randomInt(900, 1800);
            redisUtils.set(SecurityConstants.USER_LOGIN_CACHE_PREFIX + cacheUserName, loginUser, ttl);
        }
    }

    /**
     * 立即清理指定用户名的登录缓存
     */
    public void evict(String userName) {
        String cacheUserName = normalizeUsernameKey(userName);
        if (cacheUserName != null) {
            redisUtils.del(SecurityConstants.USER_LOGIN_CACHE_PREFIX + cacheUserName);
        }
    }

    public long authorizationRevision(Long userId) {
        if (userId == null) {
            return 0L;
        }
        Long revision = redisUtils.get(CacheKey.ROLE_AUTH_REVISION + userId, Long.class);
        return revision == null ? 0L : revision;
    }

    public String authorizationCacheKey(String prefix, Long userId) {
        return authorizationCacheKey(prefix, userId, authorizationRevision(userId));
    }

    private String authorizationCacheKey(String prefix, Long userId, long revision) {
        return revision == 0 ? prefix + userId : prefix + userId + ":" + revision;
    }

    public void advanceAuthorizationRevision(Long userId) {
        if (userId != null) {
            redisUtils.increment(CacheKey.ROLE_AUTH_REVISION + userId);
        }
    }

    public void evictAuthorizationCaches(Long userId, String... prefixes) {
        if (userId == null || prefixes == null) {
            return;
        }
        long revision = authorizationRevision(userId);
        for (String prefix : prefixes) {
            redisUtils.del(authorizationCacheKey(prefix, userId, revision));
        }
    }

    /**
     * 在当前事务提交后执行回调；无活跃事务同步时立即执行
     */
    public static void runAfterCommit(Runnable action) {
        if (action == null) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
