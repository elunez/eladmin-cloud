package vip.eladmin.system.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.RedisUtils;
import java.util.Collections;

/**
 * WebSocket 握手凭据消费与在线会话校验（凭据由 eladmin-auth 签发并写入共享 Redis）
 */
@Service
@RequiredArgsConstructor
public class WebSocketTicketService {

    private static final String TICKET_PREFIX = "websocket::ticket:";
    private static final RedisScript<String> TAKE_TICKET = new DefaultRedisScript<>(
            "local ticket = redis.call('GET', KEYS[1]); " +
                    "if ticket then redis.call('DEL', KEYS[1]); end; return ticket", String.class);

    private final StringRedisTemplate redisTemplate;
    private final RedisUtils redisUtils;
    private final JwtTokenHelper jwtTokenHelper;

    public Connection consumeTicket(String ticket, String channel) {
        if (ticket == null || !ticket.matches("[a-f0-9]{32}")) {
            return null;
        }
        String value = redisTemplate.execute(TAKE_TICKET, Collections.singletonList(TICKET_PREFIX + ticket));
        if (value == null) {
            return null;
        }
        String[] parts = value.split("\\|", 3);
        if (parts.length != 3 || !parts[0].equals(channel) || !isSessionActive(parts[1])) {
            return null;
        }
        return new Connection(parts[1], Long.valueOf(parts[2]));
    }

    public boolean isSessionActive(String sessionId) {
        return sessionId != null && redisUtils.hasKey(jwtTokenHelper.sessionKey(sessionId));
    }

    public record Connection(String sessionId, Long userId) {
    }
}
