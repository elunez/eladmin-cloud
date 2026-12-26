package vip.eladmin.gateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import vip.eladmin.common.config.properties.InternalAuthProperties;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.gateway.config.GatewayProperties;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class GatewaySecurityGlobalFilterTest {

    private final GatewayProperties properties = new GatewayProperties();
    private final InternalAuthProperties auth = new InternalAuthProperties();
    private final GatewaySecurityGlobalFilter filter = new GatewaySecurityGlobalFilter(properties, auth, null, null);

    @Test
    void shouldCleanBothUsernameHeadersAndPreserveChineseNames() {
        auth.setInternalSecret("test-only");
        ServerHttpRequest request = MockServerHttpRequest.get("/api/auth/info")
                .header(SecurityConstants.HEADER_USERNAME, "old")
                .header(SecurityConstants.HEADER_USERNAME_ENCODED, "old-encoded").build();
        HttpHeaders headers = filter.sanitizeHeaders(request, "127.0.0.1", 1L, "张三", "sid").getHeaders();
        assertNull(headers.getFirst(SecurityConstants.HEADER_USERNAME));
        String encoded = headers.getFirst(SecurityConstants.HEADER_USERNAME_ENCODED);
        assertEquals("张三", new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8));
        HttpHeaders ascii = filter.sanitizeHeaders(request, "127.0.0.1", 1L, "admin", "sid").getHeaders();
        assertEquals("admin", ascii.getFirst(SecurityConstants.HEADER_USERNAME));
        assertNull(ascii.getFirst(SecurityConstants.HEADER_USERNAME_ENCODED));
    }

    @Test
    void shouldTrustForwardedIpOnlyFromConfiguredProxy() {
        ServerHttpRequest local = fromPeer("127.0.0.1", "192.0.2.1");
        assertEquals("127.0.0.1", filter.resolveClientIp(local));
        properties.setTrustForwardHeaders(true);
        assertEquals("192.0.2.1", filter.resolveClientIp(local));
        assertEquals("192.0.2.2", filter.resolveClientIp(fromPeer("192.0.2.2", "192.0.2.1")));
        assertEquals("127.0.0.1", filter.resolveClientIp(fromPeer("127.0.0.1", "invalid")));
    }

    private ServerHttpRequest fromPeer(String peer, String forwarded) {
        return MockServerHttpRequest.get("/api/auth/code")
                .remoteAddress(new InetSocketAddress(peer, 80)).header("X-Real-IP", forwarded).build();
    }
}
