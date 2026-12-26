package vip.eladmin.auth.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import vip.eladmin.api.system.client.SystemInternalClient;
import vip.eladmin.api.system.dto.AuthUserDetailDto;
import vip.eladmin.auth.config.LoginProperties;
import vip.eladmin.auth.model.AuthUserReq;
import vip.eladmin.auth.service.AuthLoginSecurityService;
import vip.eladmin.auth.service.AuthSessionService;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.config.properties.RsaProperties;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.security.UserContextCache;
import vip.eladmin.common.token.JwtTokenHelper;
import vip.eladmin.common.utils.RsaUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock private ConfigApi configApi;
    @Mock private LoginProperties loginProperties;
    @Mock private RsaProperties rsaProperties;
    @Mock private PasswordEncoder encoder;
    @Mock private UserContextCache cache;
    @Mock private AuthLoginSecurityService security;
    @Mock private SystemInternalClient system;
    @Mock private AuthSessionService sessions;
    @Mock private JwtTokenHelper tokens;
    @InjectMocks private AuthController controller;

    @Test
    void rejectedLoginCannotPublishStaleContext() throws Exception {
        RsaUtils.RsaKeyPair pair = RsaUtils.generateKeyPair();
        when(rsaProperties.getPrivateKey()).thenReturn(pair.getPrivateKey());
        AuthUserReq input = new AuthUserReq();
        input.setUsername("Alice");
        input.setPassword(RsaUtils.encryptByPublicKey(pair.getPublicKey(), "sample-password"));
        AuthUserDetailDto detail = AuthUserDetailDto.builder().id(7L).username("alice")
                .enabled(true).password("old-hash").authorizationRevision(3L).build();
        when(system.getLoginUserDetail("Alice")).thenReturn(detail);
        when(encoder.matches("sample-password", "old-hash")).thenReturn(true);
        when(tokens.createToken(7L, "alice")).thenReturn("token");
        MockHttpServletRequest request = new MockHttpServletRequest();
        BadRequestException changed = new BadRequestException("账号信息已变更，请重新登录");
        doThrow(changed).when(sessions).saveSession(detail, "token", request, false);

        assertSame(changed, assertThrows(BadRequestException.class, () -> controller.login(input, request)));
        verifyNoInteractions(cache);
    }
}
