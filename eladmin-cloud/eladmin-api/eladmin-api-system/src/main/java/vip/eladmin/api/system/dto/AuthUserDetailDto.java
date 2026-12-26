package vip.eladmin.api.system.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.eladmin.common.model.LoginUser;
import java.io.Serializable;
import java.util.Date;
import java.util.Set;

/**
 * 内部登录认证用户明细（仅供 eladmin-auth 登录验密与签发 Token 使用）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthUserDetailDto implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private String username;
    private String nickName;
    private String gender;
    private String phone;
    private String email;
    private String avatarName;
    private String password;
    private Boolean enabled;
    private Long deptId;
    private String deptName;
    private Date pwdResetTime;
    private Boolean superAdmin;
    private long authorizationRevision;
    private Set<String> roles;
    private Set<String> permissions;

    public LoginUser toLoginUser() {
        return LoginUser.builder()
                .userId(id)
                .username(username)
                .nickName(nickName)
                .deptId(deptId)
                .deptName(deptName)
                .enabled(enabled)
                .isAdmin(superAdmin)
                .authorizationRevision(authorizationRevision)
                .roles(roles)
                .permissions(permissions)
                .build();
    }
}
