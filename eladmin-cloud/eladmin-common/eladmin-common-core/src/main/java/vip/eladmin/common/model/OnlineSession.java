package vip.eladmin.common.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;

/**
 * 存储在 Redis 中的在线会话记录（下沉至 common-core，避免跨服务多态反序列化冲突）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OnlineSession implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 在线用户展示信息 */
    private OnlineUserDto user;

    /** 令牌 SHA-256 摘要 */
    private String tokenHash;

    /** 签发该会话对应的用户 ID */
    private Long userId;
}
