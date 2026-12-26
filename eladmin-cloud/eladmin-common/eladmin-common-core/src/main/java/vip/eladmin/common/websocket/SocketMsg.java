package vip.eladmin.common.websocket;

import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;

/**
 * WebSocket 推送消息载荷
 */
@Data
@NoArgsConstructor
public class SocketMsg implements Serializable {

    private static final long serialVersionUID = 1L;

    private String msg;
    private MsgType msgType;
    private Object data;

    public SocketMsg(String msg, MsgType msgType) {
        this.msg = msg;
        this.msgType = msgType;
    }

    public SocketMsg(String msg, MsgType msgType, Object data) {
        this.msg = msg;
        this.msgType = msgType;
        this.data = data;
    }
}
