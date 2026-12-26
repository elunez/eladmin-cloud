package vip.eladmin.system.service.impl;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.api.StorageApi;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.security.UserContextCache;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.model.entity.User;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserAvatarTest {

    private final UserMapper users = mock(UserMapper.class);
    private final StorageApi storage = mock(StorageApi.class);
    private final UserContextCache cache = mock(UserContextCache.class);
    private final MockMultipartFile file = new MockMultipartFile("avatar", "a.png", "image/png", new byte[]{1});
    private UserServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        LoginUser principal = LoginUser.builder().userId(7L).username("alice").build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, Collections.emptyList()));
        ObjectProvider<StorageApi> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(storage);
        when(storage.uploadPublic(eq("a.png"), eq("image/png"), any(byte[].class), eq("avatar")))
                .thenReturn(StorageApi.UploadResult.builder().objectKey("new-key").url("new-url").build());
        User user = new User();
        user.setId(7L);
        user.setUsername("alice");
        user.setAvatarPath("old-key");
        user.setEnabled(true);
        user.setPassword("old-value");
        when(users.lockAvatarForUpdate(7L)).thenReturn(user);
        service = new UserServiceImpl(users, null, null, null, null, null, null, provider, null, cache,
                null, null, new TransactionTemplate(new LocalTransactionManager()), mock(ConfigApi.class), null);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldUpdateOnlyAvatarAndDeleteOldObjectAfterCommit() {
        when(users.updateById(any(User.class))).thenReturn(1);
        assertEquals("new-url", service.updateAvatar(file).get("avatar"));
        ArgumentCaptor<User> update = ArgumentCaptor.forClass(User.class);
        verify(users).updateById(update.capture());
        assertEquals(7L, update.getValue().getId());
        assertEquals("new-key", update.getValue().getAvatarPath());
        assertEquals("new-url", update.getValue().getAvatarName());
        assertNull(update.getValue().getUsername());
        assertNull(update.getValue().getPassword());
        assertNull(update.getValue().getEnabled());
        verify(cache).evict("alice");
        verify(storage).deleteByObjectKey("old-key");
        verify(storage, never()).deleteByObjectKey("new-key");
    }

    @Test
    void shouldCompensateNewObjectOnlyOnRollback() {
        when(users.updateById(any(User.class))).thenReturn(0);
        assertThrows(BadRequestException.class, () -> service.updateAvatar(file));
        verify(storage).deleteByObjectKey("new-key");
        verify(storage, never()).deleteByObjectKey("old-key");
        verifyNoInteractions(cache);
    }

    /** 只驱动 Spring 事务同步回调，不创建数据源。 */
    private class LocalTransactionManager extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            verify(storage).uploadPublic(anyString(), anyString(), any(byte[].class), eq("avatar"));
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            verify(storage, never()).deleteByObjectKey(anyString());
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            verify(storage, never()).deleteByObjectKey(anyString());
        }
    }
}
