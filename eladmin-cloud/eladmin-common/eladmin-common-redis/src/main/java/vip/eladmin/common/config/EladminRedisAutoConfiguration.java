package vip.eladmin.common.config;

import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.RedisTemplate;
import vip.eladmin.common.aspect.LimitAspect;
import vip.eladmin.common.utils.RedisUtils;

/**
 * 公共 Redis、Redisson 与限流切面自动装配
 */
@AutoConfiguration(before = {DataRedisAutoConfiguration.class, CacheAutoConfiguration.class})
@Import({RedisConfiguration.class, RedissonConfiguration.class})
public class EladminRedisAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public RedisUtils redisUtils(RedisTemplate<Object, Object> redisTemplate) {
        return new RedisUtils(redisTemplate);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnClass({HttpServletRequest.class, Aspect.class})
    public LimitAspect limitAspect(RedisTemplate<Object, Object> redisTemplate) {
        return new LimitAspect(redisTemplate);
    }
}
