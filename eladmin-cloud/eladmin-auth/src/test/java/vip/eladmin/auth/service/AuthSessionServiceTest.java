package vip.eladmin.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import vip.eladmin.common.config.properties.JwtProperties;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.OnlineSession;
import vip.eladmin.common.model.OnlineUserDto;
import vip.eladmin.common.token.JwtTokenHelper;
import java.util.Arrays;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthSessionServiceTest {

    private final JwtTokenHelper tokens = new JwtTokenHelper(new JwtProperties());
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final AuthSessionService service = new AuthSessionService(tokens, null, redis, null);
    private final String index = "online_index:online_token:7";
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
        service.storeSession(session(), true);
        verify(redis).execute(any(RedisScript.class), eq(Arrays.asList(index, newKey, concurrentKey)),
                eq("single"), eq(concurrentKey), anyString(), eq("14400000"), eq(newKey));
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
        assertThrows(BadRequestException.class, () -> service.storeSession(session(), true));
        verify(redis, never()).convertAndSend(anyString(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void multiLoginDoesNotRemoveOtherSessions() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(1L);
        service.storeSession(session(), false);
        verify(redis).execute(any(RedisScript.class), eq(Arrays.asList(index, newKey)),
                eq("multi"), eq(""), anyString(), eq("14400000"), startsWith("multi:"));
        verify(redis, never()).convertAndSend(anyString(), anyString());
    }
}
