package vip.eladmin.common.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.util.Date;

/**
 * 在线用户展示模型（下沉至 common-core，供 Gateway / Auth / System 共享反序列化）
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class OnlineUserDto implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 会话唯一标识 */
    private String sessionId;

    /** 用户名 */
    private String userName;

    /** 昵称 */
    private String nickName;

    /** 岗位/部门名称 */
    private String dept;

    /** 浏览器 */
    private String browser;

    /** 登录 IP */
    private String ip;

    /** 登录地点 */
    private String address;

    /** 登录时间 */
    private Date loginTime;
}
