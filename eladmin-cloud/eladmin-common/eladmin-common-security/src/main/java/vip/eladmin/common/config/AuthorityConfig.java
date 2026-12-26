package vip.eladmin.common.config;

import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.utils.SecurityUtils;
import vip.eladmin.common.utils.StringUtils;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Spring Security 权限与角色判定表达式 Bean（{@code @el}），直接基于当前 {@link LoginUser} 判定
 */
public class AuthorityConfig {

    /**
     * 判断当前用户是否拥有指定菜单/按钮权限（超级管理员默认放行；未传参数时仅放行超级管理员）
     */
    public Boolean check(String... permissions) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (Boolean.TRUE.equals(loginUser.getIsAdmin())) {
            return true;
        }
        if (permissions == null || permissions.length == 0) {
            return false;
        }
        Set<String> userPermissions = loginUser.getPermissions();
        for (String permission : permissions) {
            if (StringUtils.isNotBlank(permission)) {
                String trimmed = permission.trim();
                if (!trimmed.startsWith(ElConstant.ROLE_PREFIX) && userPermissions.contains(trimmed)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 判断当前用户是否拥有超级管理员角色
     */
    public Boolean isSuperAdmin() {
        return Boolean.TRUE.equals(SecurityUtils.getLoginUser().getIsAdmin());
    }

    /**
     * 判断当前用户是否拥有指定角色编码（超级管理员默认放行）
     */
    public Boolean hasRole(String role) {
        return hasAnyRole(role);
    }

    /**
     * 判断当前用户是否拥有任意一个指定角色编码（超级管理员默认放行）
     */
    public Boolean hasAnyRole(String... roles) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (Boolean.TRUE.equals(loginUser.getIsAdmin())) {
            return true;
        }
        if (roles == null || roles.length == 0) {
            return false;
        }
        Set<String> userRoles = normalizeRoles(loginUser.getRoles());
        for (String role : roles) {
            if (StringUtils.isNotBlank(role)) {
                String trimmed = role.trim();
                String normalized = trimmed.startsWith(ElConstant.ROLE_PREFIX)
                        ? trimmed.substring(ElConstant.ROLE_PREFIX.length())
                        : trimmed;
                if (userRoles.contains(normalized)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Set<String> normalizeRoles(Set<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> result = new HashSet<>(roles.size());
        for (String role : roles) {
            if (StringUtils.isNotBlank(role)) {
                String trimmed = role.trim();
                result.add(trimmed.startsWith(ElConstant.ROLE_PREFIX)
                        ? trimmed.substring(ElConstant.ROLE_PREFIX.length())
                        : trimmed);
            }
        }
        return result;
    }
}
