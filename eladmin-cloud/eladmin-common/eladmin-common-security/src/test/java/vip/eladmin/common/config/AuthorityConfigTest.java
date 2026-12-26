package vip.eladmin.common.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import vip.eladmin.common.model.LoginUser;
import java.util.Collections;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class AuthorityConfigTest {

    private final AuthorityConfig authorityConfig = new AuthorityConfig();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void superAdminShouldPassAllChecks() {
        LoginUser admin = LoginUser.builder()
                .userId(1L).username("admin").enabled(true).isAdmin(true)
                .roles(Set.of("super_admin")).permissions(Collections.emptySet())
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, "tok", Collections.emptyList()));

        assertTrue(authorityConfig.check("user:add"));
        assertTrue(authorityConfig.check());
        assertTrue(authorityConfig.isSuperAdmin());
        assertTrue(authorityConfig.hasRole("auditor"));
    }

    @Test
    void normalUserShouldOnlyPassGrantedPermissions() {
        LoginUser user = LoginUser.builder()
                .userId(2L).username("test").enabled(true).isAdmin(false)
                .roles(Set.of("user")).permissions(Set.of("user:list", "dept:list"))
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, "tok", Collections.emptyList()));

        assertEquals("test", SecurityContextHolder.getContext().getAuthentication().getName());
        assertTrue(authorityConfig.check("user:list"));
        assertFalse(authorityConfig.check("user:del"));
        assertFalse(authorityConfig.check());
        assertTrue(authorityConfig.hasRole("user"));
        assertFalse(authorityConfig.hasRole("super_admin"));
    }
}
