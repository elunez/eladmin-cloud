package vip.eladmin.common.token;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import vip.eladmin.common.config.properties.JwtProperties;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.model.OnlineSession;
import vip.eladmin.common.model.OnlineUserDto;
import vip.eladmin.common.utils.JsonUtils;
import java.util.Base64;
import java.util.Date;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class JwtTokenHelperTest {

    @Test
    void shouldCreateParseAndDeriveSessionKey() {
        JwtProperties properties = new JwtProperties();
        properties.setBase64Secret(Base64.getEncoder().encodeToString(new byte[64]));
        JwtTokenHelper helper = new JwtTokenHelper(properties);

        String token = helper.createToken(1L, "admin");
        Claims claims = helper.getClaims(token);

        assertEquals("admin", claims.getSubject());
        assertEquals(1L, helper.getUserId(claims));
        String sessionId = helper.getSessionId(token);
        assertNotNull(sessionId);
        assertEquals("online_session:online_token:" + sessionId, helper.sessionKey(sessionId));
        assertEquals(helper.sessionKey(sessionId), helper.loginKey(token));
        assertEquals(token, helper.extractBearerToken("Bearer " + token));
    }

    @Test
    void shouldUseConfiguredOnlineKeyForLoginAndUserScans() {
        JwtProperties properties = new JwtProperties();
        properties.setBase64Secret(Base64.getEncoder().encodeToString(new byte[64]));
        properties.setOnlineKey("custom:");
        JwtTokenHelper helper = new JwtTokenHelper(properties);
        String token = helper.createToken(1L, "admin");

        assertEquals("online_session:custom:", helper.sessionKeyPrefix());
        assertEquals("online_session:custom:" + helper.getSessionId(token), helper.loginKey(token));
        assertTrue(helper.loginKey(token).startsWith(helper.sessionKeyPrefix("admin")));
    }

    @Test
    void shouldRoundTripSharedSessionAndLoginUserWithJackson3() {
        OnlineUserDto dto = new OnlineUserDto("sid-1", "admin", "管理员", "研发部", "Chrome", "127.0.0.1", "内网", new Date());
        OnlineSession session = new OnlineSession(dto, "hash-abc", 1L);
        String sessionJson = JsonUtils.toJson(session);
        OnlineSession parsedSession = JsonUtils.fromJson(sessionJson, OnlineSession.class);
        assertEquals("hash-abc", parsedSession.getTokenHash());
        assertEquals(1L, parsedSession.getUserId());
        assertEquals("admin", parsedSession.getUser().getUserName());

        LoginUser loginUser = LoginUser.builder()
                .userId(1L)
                .username("admin")
                .enabled(true)
                .isAdmin(true)
                .authorizationRevision(3L)
                .roles(Set.of("super_admin"))
                .permissions(Set.of("user:list"))
                .build();
        String userJson = JsonUtils.toJson(loginUser);
        assertFalse(JsonUtils.readTree(userJson).has("name"));
        LoginUser parsedUser = JsonUtils.fromJson(userJson, LoginUser.class);
        assertEquals(1L, parsedUser.getUserId());
        assertEquals(3L, parsedUser.getAuthorizationRevision());
        assertTrue(parsedUser.getPermissions().contains("user:list"));
    }
}
