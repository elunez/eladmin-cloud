package vip.eladmin.common.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.eladmin.common.websocket.SocketMsg;
import java.io.Serializable;
import java.util.Set;

/**
 * WebSocket 跨实例 Redis Pub/Sub 广播信令模型
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WebSocketEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    public enum Action {
        /** 向全部在线客户端推送 */
        SEND_ALL,
        /** 向指定用户 ID 集合推送 */
        SEND_USERS,
        /** 按通道 sid 推送 */
        SEND_SID,
        /** 强制关闭指定在线会话的 WebSocket 连接 */
        CLOSE_SESSION
    }

    private Action action;
    private SocketMsg socketMsg;
    private String sid;
    private Set<Long> userIds;
    private String sessionId;

    public static WebSocketEvent sendAll(SocketMsg msg) {
        return WebSocketEvent.builder().action(Action.SEND_ALL).socketMsg(msg).build();
    }

    public static WebSocketEvent sendToUsers(SocketMsg msg, Set<Long> userIds) {
        return WebSocketEvent.builder().action(Action.SEND_USERS).socketMsg(msg).userIds(userIds).build();
    }

    public static WebSocketEvent sendToSid(SocketMsg msg, String sid) {
        return WebSocketEvent.builder().action(Action.SEND_SID).socketMsg(msg).sid(sid).build();
    }

    public static WebSocketEvent closeSession(String sessionId) {
        return WebSocketEvent.builder().action(Action.CLOSE_SESSION).sessionId(sessionId).build();
    }
}
