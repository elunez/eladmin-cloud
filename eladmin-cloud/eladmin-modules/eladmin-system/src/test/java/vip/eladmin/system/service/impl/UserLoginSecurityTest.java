package vip.eladmin.system.service.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vip.eladmin.api.system.dto.AuthUserDetailDto;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.security.UserContextCache;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.system.auth.service.OnlineUserService;
import vip.eladmin.system.auth.service.UserApiImpl;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.resp.AuthorityDto;
import vip.eladmin.system.service.AuthorizationService;
import vip.eladmin.system.service.RoleService;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserLoginSecurityTest {

    @Mock private UserMapper users;
    @Mock private RoleService roles;
    @Mock private AuthorizationService authorization;
    @Mock private UserContextCache cache;
    @Mock private RedisUtils redis;
    @Mock private OnlineUserService sessions;
    @Mock private PasswordEncoder encoder;
    @InjectMocks private UserServiceImpl service;

    @Test
    void loginReadsRevisionBeforePasswordAndUsesCanonicalName() {
        User user = account(7L, "alice");
        when(users.findBasicByUsername("Alice")).thenReturn(user);
        when(users.findByUsername("Alice")).thenReturn(user);
        when(cache.authorizationRevision(7L)).thenReturn(3L);
        when(roles.buildPermissions(user)).thenReturn(Arrays.asList(new AuthorityDto("ROLE_editor"), new AuthorityDto("user:list")));

        AuthUserDetailDto detail = service.getLoginData(" Alice ");

        InOrder order = inOrder(users, cache);
        order.verify(users).findBasicByUsername("Alice");
        order.verify(cache).authorizationRevision(7L);
        order.verify(users).findByUsername("Alice");
        assertEquals(3L, detail.getAuthorizationRevision());
        assertEquals("alice", detail.getUsername());
        assertEquals("old-hash", detail.getPassword());
        assertEquals(Collections.singleton("editor"), detail.getRoles());
        assertEquals(Collections.singleton("user:list"), detail.getPermissions());
        verify(cache, never()).put(anyString(), any());
    }

    @Test
    void rejectsAliasesAndUsernameReassignmentBetweenQueries() {
        User user = account(7L, "alice");
        when(users.findBasicByUsername(anyString())).thenReturn(user);
        when(users.findByUsername("alice")).thenReturn(account(8L, "alice"));

        assertNull(service.getLoginData("álice"));
        assertNull(service.getLoginData("ａｌｉｃｅ"));
        assertNull(service.getLoginData("alice"));

        verify(users, times(1)).findByUsername(anyString());
        verifyNoInteractions(roles);
    }

    @Test
    void cacheMissDiscardsContextIfRevisionChangedDuringLoad() {
        User user = account(7L, "alice");
        when(users.findBasicByUsername("alice")).thenReturn(user);
        when(users.findByUsername("alice")).thenReturn(user);
        when(cache.authorizationRevision(7L)).thenReturn(3L, 4L);
        UserApiImpl api = new UserApiImpl(service, cache);

        assertNull(api.getByUsername("alice"));
        verify(cache, never()).put(anyString(), any());
    }

    @Test
    void concurrentPasswordChangeCannotOverwriteNewHash() {
        User verified = account(7L, "alice");
        assertThrows(BadRequestException.class, () -> service.updatePass(verified, "new-hash"));
        verify(users).updatePass(same(verified), eq("new-hash"), any(Date.class));
        verifyNoInteractions(cache, redis, sessions);
    }

    @Test
    void passwordChangeRevokesSessionsOnlyAfterCommit() {
        when(users.updatePass(any(User.class), eq("new-hash"), any(Date.class))).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.updatePass(account(7L, "alice"), "new-hash");
            verifyNoInteractions(cache, redis, sessions);
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);

            InOrder order = inOrder(cache, sessions);
            order.verify(cache).advanceAuthorizationRevision(7L);
            order.verify(cache).evict("alice");
            order.verify(sessions).kickOutForUsername("alice");
            verify(redis).del(CacheKey.USER_ID + 7L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void renamedAccountAbortsResetBeforeSchedulingCleanup() {
        User target = account(7L, "alice");
        when(users.selectByIds(Collections.singleton(7L))).thenReturn(Collections.singletonList(target));
        when(encoder.encode(anyString())).thenReturn("new-hash");

        assertThrows(BadRequestException.class, () -> service.resetPwd(Collections.singleton(7L)));
        verify(users).resetPwd(same(target), eq("new-hash"), any(Date.class));
        verifyNoInteractions(cache, redis, sessions);
    }

    @Test
    void resetReportsPartialFailureAfterAttemptingEveryAccountAndCleanupStep() {
        Set<Long> ids = new LinkedHashSet<>(Arrays.asList(7L, 8L));
        List<User> targets = Arrays.asList(account(7L, "alice"), account(8L, "bob"));
        User operator = account(2L, "operator");
        when(authorization.getCurrentOperator()).thenReturn(operator);
        when(users.selectByIds(ids)).thenReturn(targets);
        when(encoder.encode(anyString())).thenReturn("new-hash");
        when(users.resetPwd(any(User.class), eq("new-hash"), any(Date.class))).thenReturn(1);
        doThrow(new IllegalStateException("Redis unavailable")).when(cache).advanceAuthorizationRevision(7L);
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.resetPwd(ids);
            verify(authorization).checkUserResetPwd(operator, targets);
            verifyNoInteractions(cache, redis, sessions);
            BadRequestException error = assertThrows(BadRequestException.class, () ->
                    TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit));

            assertEquals(503, error.getStatus());
            assertTrue(error.getMessage().contains("密码已更新"));
            for (User target : targets) {
                verify(cache).advanceAuthorizationRevision(target.getId());
                verify(cache).evict(target.getUsername());
                verify(sessions).kickOutForUsername(target.getUsername());
                verify(redis).del(CacheKey.USER_ID + target.getId());
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private User account(Long id, String name) {
        User user = new User();
        user.setId(id);
        user.setUsername(name);
        user.setEnabled(true);
        user.setPassword("old-hash");
        return user;
    }
}
