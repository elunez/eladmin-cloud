package vip.eladmin.common.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.security.Principal;
import java.util.Collections;
import java.util.Set;

/**
 * 当前登录用户上下文（存入共享 Redis 缓存，供网关及全部微服务统一读取，无业务实体依赖）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginUser implements Serializable, Principal {

    private static final long serialVersionUID = 1L;

    /** 用户 ID */
    private Long userId;

    /** 规范用户名 */
    private String username;

    /** 用户昵称 */
    private String nickName;

    /** 所属部门 ID */
    private Long deptId;

    /** 所属部门名称 */
    private String deptName;

    /** 账号启用状态 */
    private Boolean enabled;

    /** 是否为超级管理员 */
    private Boolean isAdmin;

    /** 权限缓存版本号（与 role::auth-revision:{userId} 对齐） */
    private long authorizationRevision;

    /** 角色编码集合（不含 ROLE_ 前缀） */
    private Set<String> roles;

    /** 菜单/按钮权限码集合 */
    private Set<String> permissions;

    /** Spring Security 的审计、日志和数据权限统一取账号名，不额外序列化 name 字段。 */
    @Override
    @JsonIgnore
    public String getName() {
        return username;
    }

    public Set<String> getRoles() {
        return roles == null ? Collections.emptySet() : roles;
    }

    public Set<String> getPermissions() {
        return permissions == null ? Collections.emptySet() : permissions;
    }
}
