package vip.eladmin.api.system.adapter;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import vip.eladmin.api.system.client.SystemInternalClient;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import java.util.Locale;

/**
 * 远程 ConfigApi 适配器：优先读取共享 Redis 缓存（config::key:*），未命中时回源 eladmin-system
 */
@RequiredArgsConstructor
public class RemoteConfigApi implements ConfigApi {

    private static final String NULL_CACHE_VALUE = "__ELADMIN_CONFIG_NULL__";

    private final SystemInternalClient systemInternalClient;
    private final ObjectProvider<RedisUtils> redisUtilsProvider;

    @Override
    public String getValue(String configKey) {
        if (StringUtils.isBlank(configKey)) {
            return null;
        }
        String key = configKey.trim();
        RedisUtils redisUtils = redisUtilsProvider.getIfAvailable();
        if (redisUtils != null) {
            String cached = redisUtils.get(CacheKey.CONFIG_KEY + key, String.class);
            if (cached != null) {
                return NULL_CACHE_VALUE.equals(cached) ? null : cached;
            }
        }
        String value = systemInternalClient.getConfigValue(key);
        return NULL_CACHE_VALUE.equals(value) ? null : value;
    }

    @Override
    public String getValue(String configKey, String defaultValue) {
        String value = getValue(configKey);
        return StringUtils.isBlank(value) ? defaultValue : value;
    }

    @Override
    public boolean getBoolean(String configKey, boolean defaultValue) {
        String value = getValue(configKey);
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized) || "1".equals(normalized) || "yes".equals(normalized)) {
            return true;
        }
        if ("false".equals(normalized) || "0".equals(normalized) || "no".equals(normalized)) {
            return false;
        }
        return defaultValue;
    }

    @Override
    public int getInt(String configKey, int defaultValue) {
        String value = getValue(configKey);
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
