package vip.eladmin.common.constant;

/**
 * 微服务安全透传头、缓存前缀与 Redis Pub/Sub 通道常量
 */
public final class SecurityConstants {

    private SecurityConstants() {
    }

    /** 网关校验后注入的可信用户 ID 头 */
    public static final String HEADER_USER_ID = "X-User-Id";

    /** 网关校验后注入的可信用户名头 */
    public static final String HEADER_USERNAME = "X-Username";

    /** 非 ASCII 用户名使用 UTF-8 Base64URL 编码，避免 HTTP 头传输损坏。 */
    public static final String HEADER_USERNAME_ENCODED = "X-Username-Encoded";

    /** 网关校验后注入的可信在线会话标识头 */
    public static final String HEADER_SESSION_ID = "X-Session-Id";

    /** 网关清洗外部伪造头后注入的可信客户端真实 IP 头 */
    public static final String HEADER_CLIENT_IP = "X-Client-Ip";

    /** 网关与微服务内部调用共享校验密钥头 */
    public static final String HEADER_INTERNAL_TOKEN = "X-Internal-Token";

    /** 用户登录上下文共享缓存键前缀 */
    public static final String USER_LOGIN_CACHE_PREFIX = "user_login_cache:";

    /** WebSocket 跨实例推送与会话关闭广播通道 */
    public static final String WS_EVENT_CHANNEL = "eladmin:ws:event";
}
