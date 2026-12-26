package vip.eladmin.system.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisKeyCommands;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.system.websocket.WebSocketBroadcaster;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OnlineUserServiceTest {

    private final JwtTokenHelper tokens = mock(JwtTokenHelper.class);
    private final WebSocketBroadcaster sockets = mock(WebSocketBroadcaster.class);

    @Test
    void kickOutPropagatesScanFailureAndReleasesConnection() {
        RedisConnectionFactory factory = mock(RedisConnectionFactory.class);
        RedisConnection connection = mock(RedisConnection.class);
        RedisKeyCommands commands = mock(RedisKeyCommands.class);
        when(factory.getConnection()).thenReturn(connection);
        when(connection.keyCommands()).thenReturn(commands);
        RuntimeException failure = new IllegalStateException("scan interrupted");
        when(commands.scan(any(ScanOptions.class))).thenThrow(failure);
        RedisTemplate<Object, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(factory);
        OnlineUserService service = new OnlineUserService(tokens, new RedisUtils(template), sockets);
        when(tokens.sessionKeyPrefix("alice")).thenReturn("sessions:alice:");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> service.kickOutForUsername("alice"));
        assertSame(failure, error.getCause());
        verify(connection).close();
        verifyNoInteractions(sockets);
    }

    @Test
    void onlyDeletesSessionsForTargetUser() {
        RedisUtils redis = mock(RedisUtils.class);
        OnlineUserService service = new OnlineUserService(tokens, redis, sockets);
        when(tokens.sessionKeyPrefix()).thenReturn("sessions:");
        when(tokens.sessionKeyPrefix("alice")).thenReturn("sessions:alice:");
        when(redis.scan("sessions:alice:*", true)).thenReturn(Arrays.asList("sessions:alice:a", "sessions:bob:b", "sessions:alice:c"));

        service.kickOutForUsername("alice");

        verify(redis).del("sessions:alice:a", "sessions:alice:c");
        verify(sockets).closeSession("alice:a");
        verify(sockets).closeSession("alice:c");
        verifyNoMoreInteractions(sockets);
    }
}
