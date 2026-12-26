package vip.eladmin.api.system.adapter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import vip.eladmin.api.system.client.SystemInternalClient;
import vip.eladmin.common.api.DataScopeProvider;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.utils.StringUtils;

/**
 * 远程 DataScopeProvider 适配器：供非 system 业务服务的 @DataScope 拦截器调用
 */
@Slf4j
@RequiredArgsConstructor
public class RemoteDataScopeProvider implements DataScopeProvider {

    private final SystemInternalClient systemInternalClient;

    @Override
    public ActionDataScope resolveCurrentScope(String permission) {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
                return ActionDataScope.denied(permission, null);
            }
            if (auth.getPrincipal() instanceof LoginUser loginUser && Boolean.TRUE.equals(loginUser.getIsAdmin())) {
                return ActionDataScope.all(permission, loginUser.getUserId(), loginUser.getUsername());
            }
            String username = auth.getName();
            if (StringUtils.isBlank(username)) {
                return ActionDataScope.denied(permission, null);
            }
            ActionDataScope scope = systemInternalClient.resolveDataScope(username, permission);
            return scope == null ? ActionDataScope.denied(permission, null) : scope;
        } catch (Exception e) {
            log.warn("远程解析数据权限失败，降级拒绝访问，permission={}: {}", permission, e.getMessage());
            return ActionDataScope.denied(permission, null);
        }
    }
}
