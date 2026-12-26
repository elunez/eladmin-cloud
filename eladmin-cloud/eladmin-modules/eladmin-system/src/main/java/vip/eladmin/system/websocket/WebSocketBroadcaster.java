package vip.eladmin.system.websocket;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.model.WebSocketEvent;
import vip.eladmin.common.utils.JsonUtils;
import vip.eladmin.common.websocket.SocketMsg;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * WebSocket 跨实例 Redis Pub/Sub 广播发布器
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketBroadcaster {

    private final StringRedisTemplate stringRedisTemplate;

    public void sendToAll(SocketMsg msg) {
        if (msg == null) {
            return;
        }
        publish(WebSocketEvent.sendAll(msg));
    }

    public void sendToUserIds(SocketMsg msg, Collection<Long> userIds) {
        if (msg == null || userIds == null || userIds.isEmpty()) {
            return;
        }
        Set<Long> targets = new LinkedHashSet<>(userIds);
        publish(WebSocketEvent.sendToUsers(msg, targets));
    }

    public void closeSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        publish(WebSocketEvent.closeSession(sessionId));
    }

    private void publish(WebSocketEvent event) {
        try {
            stringRedisTemplate.convertAndSend(SecurityConstants.WS_EVENT_CHANNEL, JsonUtils.toJson(event));
        } catch (Exception e) {
            log.warn("发布 WebSocket Redis 广播失败，回退本实例执行: {}", e.getMessage());
            dispatchLocal(event);
        }
    }

    static void dispatchLocal(WebSocketEvent event) {
        if (event == null || event.getAction() == null) {
            return;
        }
        switch (event.getAction()) {
            case SEND_ALL -> SystemWebSocketServer.sendToAllLocal(event.getSocketMsg());
            case SEND_USERS -> SystemWebSocketServer.sendToUserIdsLocal(event.getSocketMsg(), event.getUserIds());
            case SEND_SID -> SystemWebSocketServer.sendInfoLocal(event.getSocketMsg(), event.getSid());
            case CLOSE_SESSION -> SystemWebSocketServer.closeSessionLocal(event.getSessionId());
        }
    }
}
