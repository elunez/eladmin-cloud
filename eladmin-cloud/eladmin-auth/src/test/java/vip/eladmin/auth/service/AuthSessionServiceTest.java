package vip.eladmin.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import vip.eladmin.common.config.properties.JwtProperties;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.OnlineSession;
import vip.eladmin.common.model.OnlineUserDto;
import vip.eladmin.common.token.JwtTokenHelper;
import java.util.Arrays;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthSessionServiceTest {

    private final JwtTokenHelper tokens = new JwtTokenHelper(new JwtProperties());
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final AuthSessionService service = new AuthSessionService(tokens, null, redis, null);
    private final String index = "online_index:online_token:7";
    private final String sourceIp = "192.0.2.1";
    private final String failKey = AuthLoginSecurityService.sourceFailKey("alice", sourceIp);
    private final String lockKey = AuthLoginSecurityService.sourceLockKey("alice", sourceIp);
    private final String revisionKey = CacheKey.ROLE_AUTH_REVISION + 7L;
    private final String prefix = tokens.sessionKeyPrefix("alice");
    private final String oldKey = prefix + "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private final String concurrentKey = prefix + "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private final String newKey = prefix + "cccccccccccccccccccccccccccccccc";

    private OnlineSession session() {
        String sessionId = newKey.substring(tokens.sessionKeyPrefix().length());
        OnlineUserDto user = new OnlineUserDto(sessionId, "alice", "Alice", "", "", "", "", new Date());
        return new OnlineSession(user, "hash", 7L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void singleLoginRetriesWithLatestIndexBeforeClosingPreviousSocket() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(index)).thenReturn(oldKey, concurrentKey);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(0L, 1L);
        service.storeSession(session(), true, 4L, sourceIp);
        verify(redis).execute(any(RedisScript.class), eq(Arrays.asList(index, newKey, revisionKey, failKey, lockKey, concurrentKey)),
                eq("single"), eq(concurrentKey), anyString(), eq("14400000"), eq(newKey), eq("4"));
        verify(redis).convertAndSend(anyString(), contains("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"));
        verify(redis, never()).scan(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedReplacementDoesNotCloseSocketsOrReturnSuccess() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(index)).thenReturn(oldKey);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(0L);
        assertThrows(BadRequestException.class, () -> service.storeSession(session(), true, 4L, sourceIp));
        verify(redis, never()).convertAndSend(anyString(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void staleRevisionIsRejectedWithoutRetryOrSocketClose() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(index)).thenReturn(oldKey);
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(-1L, 1L);

        BadRequestException error = assertThrows(BadRequestException.class, () -> service.storeSession(session(), true, 3L, sourceIp));

        assertEquals("账号信息已变更，请重新登录", error.getMessage());
        verify(redis).execute(any(RedisScript.class), eq(Arrays.asList(index, newKey, revisionKey, failKey, lockKey, oldKey)),
                eq("single"), eq(oldKey), anyString(), anyString(), eq(newKey), eq("3"));
        verify(redis, never()).convertAndSend(anyString(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void multiLoginDoesNotRemoveOtherSessions() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(1L);
        service.storeSession(session(), false, 0L, sourceIp);
        verify(redis).execute(any(RedisScript.class), eq(Arrays.asList(index, newKey, revisionKey, failKey, lockKey)),
                eq("multi"), eq(""), anyString(), eq("14400000"), startsWith("multi:"), eq("0"));
        verify(redis, never()).convertAndSend(anyString(), anyString());
    }
}
