package vip.eladmin.common.websocket;

/**
 * WebSocket 消息类型
 */
public enum MsgType {
    /** 连接/心跳 */
    CONNECT,
    /** 关闭 */
    CLOSE,
    /** 信息 */
    INFO,
    /** 错误 */
    ERROR,
    /** 站内信通知 */
    NOTICE
}
