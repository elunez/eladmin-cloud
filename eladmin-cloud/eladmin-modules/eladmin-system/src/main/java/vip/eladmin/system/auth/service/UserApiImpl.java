package vip.eladmin.system.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.eladmin.api.system.dto.AuthUserDetailDto;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.security.UserContextCache;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.model.entity.Dept;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.service.UserService;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 系统服务本地 UserApi 实现（直接读写共享 LoginUser 缓存，零跨服务反序列化依赖）
 */
@Service
@RequiredArgsConstructor
public class UserApiImpl implements UserApi {

    private final UserService userService;
    private final UserContextCache userContextCache;

    @Override
    public LoginUser getByUsername(String username) {
        LoginUser cached = userContextCache.get(username);
        if (cached != null) {
            return cached;
        }
        AuthUserDetailDto detail = userService.getLoginData(username);
        if (detail == null || detail.getAuthorizationRevision() != userContextCache.authorizationRevision(detail.getId())) {
            return null;
        }
        LoginUser loginUser = detail.toLoginUser();
        if (Boolean.TRUE.equals(loginUser.getEnabled())) {
            userContextCache.put(loginUser.getUsername(), loginUser);
        }
        return loginUser;
    }

    @Override
    public LoginUser getById(Long userId) {
        if (userId == null) {
            return null;
        }
        User user = userService.findById(userId);
        if (user == null) {
            return null;
        }
        Set<String> roles = new LinkedHashSet<>();
        if (user.getRoles() != null) {
            for (Role role : user.getRoles()) {
                if (role != null && StringUtils.isNotBlank(role.getCode())) {
                    roles.add(role.getCode());
                }
            }
        }
        Dept dept = user.getDept();
        return LoginUser.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .nickName(user.getNickName())
                .deptId(user.getDeptId())
                .deptName(dept == null ? null : dept.getName())
                .enabled(user.getEnabled())
                .isAdmin(roles.contains(ElConstant.SUPER_ADMIN_ROLE))
                .authorizationRevision(userContextCache.authorizationRevision(user.getId()))
                .roles(roles)
                .permissions(Collections.emptySet())
                .build();
    }
}
