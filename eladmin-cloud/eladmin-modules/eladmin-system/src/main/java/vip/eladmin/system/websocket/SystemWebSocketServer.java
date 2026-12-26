package vip.eladmin.system.websocket;

import jakarta.websocket.CloseReason;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.PathParam;
import jakarta.websocket.server.ServerEndpoint;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import vip.eladmin.common.utils.JsonUtils;
import vip.eladmin.common.utils.SpringBeanHolder;
import vip.eladmin.common.websocket.MsgType;
import vip.eladmin.common.websocket.SocketMsg;
import vip.eladmin.system.auth.service.WebSocketTicketService;
import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 系统实时推送 WebSocket 服务端点（网关路径：/api/system/webSocket/{sid}，配合 Redis Pub/Sub 支持多副本广播）
 */
@Slf4j
@Component
@ServerEndpoint("/system/webSocket/{sid}")
public class SystemWebSocketServer {

    private static final CopyOnWriteArraySet<SystemWebSocketServer> WEB_SOCKET_SET = new CopyOnWriteArraySet<>();

    private Session session;
    private String sid = "";
    private Long userId;
    private String sessionId;
    private WebSocketTicketService ticketService;

    @OnOpen
    public void onOpen(Session session, @PathParam("sid") String sid) {
        this.session = session;
        this.sid = sid == null ? "" : sid;
        if (!authenticate(session)) {
            closeUnauthorized();
            return;
        }
        WEB_SOCKET_SET.add(this);
        checkSession();
    }

    @OnClose
    public void onClose() {
        WEB_SOCKET_SET.remove(this);
    }

    @OnMessage
    public void onMessage(String message, Session session) {
        if (message != null && "ping".equalsIgnoreCase(message.trim())) {
            try {
                sendMessage(JsonUtils.toJson(new SocketMsg("pong", MsgType.CONNECT)));
            } catch (IOException ignored) {
            }
            return;
        }
        log.debug("收到来自 {} ({}) 的 WebSocket 消息（已忽略广播）", userId, sid);
    }

    @OnError
    public void onError(Session session, Throwable error) {
        WEB_SOCKET_SET.remove(this);
        log.error("WebSocket 发生错误", error);
    }

    private boolean authenticate(Session session) {
        try {
            Map<String, List<String>> params = session.getRequestParameterMap();
            List<String> tickets = params == null ? null : params.get("ticket");
            if (tickets == null || tickets.size() != 1) {
                return false;
            }
            ticketService = SpringBeanHolder.getBean(WebSocketTicketService.class);
            WebSocketTicketService.Connection connection = ticketService.consumeTicket(tickets.get(0), sid);
            if (connection == null) {
                return false;
            }
            sessionId = connection.sessionId();
            userId = connection.userId();
            return true;
        } catch (Exception e) {
            log.warn("WebSocket 鉴权失败，异常类型：{}", e.getClass().getSimpleName());
            return false;
        }
    }

    private boolean checkSession() {
        if (ticketService != null && ticketService.isSessionActive(sessionId)) {
            return true;
        }
        closeUnauthorized();
        return false;
    }

    private void closeUnauthorized() {
        WEB_SOCKET_SET.remove(this);
        Session currentSession = this.session;
        if (currentSession == null) {
            return;
        }
        synchronized (currentSession) {
            if (!currentSession.isOpen()) {
                return;
            }
            try {
                currentSession.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, "会话已失效"));
            } catch (IOException | IllegalStateException e) {
                log.debug("关闭 WebSocket 会话失败", e);
            }
        }
    }

    public static void closeSessionLocal(String sessionId) {
        for (SystemWebSocketServer socket : WEB_SOCKET_SET) {
            if (Objects.equals(sessionId, socket.sessionId)) {
                socket.closeUnauthorized();
            }
        }
    }

    private void sendMessage(String message) throws IOException {
        Session currentSession = this.session;
        if (currentSession == null || !currentSession.isOpen()) {
            return;
        }
        synchronized (currentSession) {
            if (currentSession.isOpen() && checkSession()) {
                currentSession.getBasicRemote().sendText(message);
            }
        }
    }

    public static void sendInfoLocal(SocketMsg socketMsg, String sid) {
        if (socketMsg == null || WEB_SOCKET_SET.isEmpty()) {
            return;
        }
        String message = JsonUtils.toJson(socketMsg);
        for (SystemWebSocketServer item : WEB_SOCKET_SET) {
            try {
                if (sid == null || sid.equals(item.sid)) {
                    item.sendMessage(message);
                }
            } catch (IOException ignored) {
            }
        }
    }

    public static void sendToAllLocal(SocketMsg socketMsg) {
        if (socketMsg == null || WEB_SOCKET_SET.isEmpty()) {
            return;
        }
        String message = JsonUtils.toJson(socketMsg);
        for (SystemWebSocketServer item : WEB_SOCKET_SET) {
            try {
                item.sendMessage(message);
            } catch (IOException ignored) {
            }
        }
    }

    public static void sendToUserIdsLocal(SocketMsg socketMsg, Collection<Long> userIds) {
        if (socketMsg == null || userIds == null || userIds.isEmpty() || WEB_SOCKET_SET.isEmpty()) {
            return;
        }
        Set<Long> targetSet = new HashSet<>();
        for (Long uid : userIds) {
            if (uid != null) {
                targetSet.add(uid);
            }
        }
        if (targetSet.isEmpty()) {
            return;
        }
        String message = JsonUtils.toJson(socketMsg);
        for (SystemWebSocketServer item : WEB_SOCKET_SET) {
            if (item.userId != null && targetSet.contains(item.userId)) {
                try {
                    item.sendMessage(message);
                } catch (IOException ignored) {
                }
            }
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        SystemWebSocketServer that = (SystemWebSocketServer) o;
        return Objects.equals(session, that.session) && Objects.equals(sid, that.sid);
    }

    @Override
    public int hashCode() {
        return Objects.hash(session, sid);
    }
}
