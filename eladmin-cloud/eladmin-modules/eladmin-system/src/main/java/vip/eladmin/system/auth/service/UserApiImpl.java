package vip.eladmin.system.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.security.UserContextCache;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.model.entity.Dept;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.resp.AuthorityDto;
import vip.eladmin.system.service.RoleService;
import vip.eladmin.system.service.UserService;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 系统服务本地 UserApi 实现（直接读写共享 LoginUser 缓存，零跨服务反序列化依赖）
 */
@Service
@RequiredArgsConstructor
public class UserApiImpl implements UserApi {

    private final UserService userService;
    private final RoleService roleService;
    private final UserContextCache userContextCache;

    @Override
    public LoginUser getByUsername(String username) {
        String normalizedRequest = UserContextCache.normalizeUsernameKey(username);
        if (normalizedRequest == null) {
            return null;
        }
        LoginUser cached = userContextCache.get(username);
        if (cached != null) {
            return cached;
        }
        User user = userService.getLoginData(username);
        if (user == null || !normalizedRequest.equals(UserContextCache.normalizeUsernameKey(user.getUsername()))) {
            return null;
        }
        long revision = userContextCache.authorizationRevision(user.getId());
        Set<String> roles = new LinkedHashSet<>();
        Set<String> permissions = new LinkedHashSet<>();
        if (Boolean.TRUE.equals(user.getEnabled())) {
            List<AuthorityDto> authorities = roleService.buildPermissions(user);
            if (authorities != null) {
                for (AuthorityDto dto : authorities) {
                    if (dto == null || StringUtils.isBlank(dto.getAuthority())) {
                        continue;
                    }
                    String auth = dto.getAuthority().trim();
                    if (auth.startsWith(ElConstant.ROLE_PREFIX)) {
                        roles.add(auth.substring(ElConstant.ROLE_PREFIX.length()));
                    } else {
                        permissions.add(auth);
                    }
                }
            }
        }
        Dept dept = user.getDept();
        LoginUser loginUser = LoginUser.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .nickName(user.getNickName())
                .deptId(user.getDeptId())
                .deptName(dept == null ? null : dept.getName())
                .enabled(user.getEnabled())
                .isAdmin(roles.contains(ElConstant.SUPER_ADMIN_ROLE))
                .authorizationRevision(revision)
                .roles(roles)
                .permissions(permissions)
                .build();
        if (Boolean.TRUE.equals(user.getEnabled())) {
            userContextCache.put(user.getUsername(), loginUser);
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
