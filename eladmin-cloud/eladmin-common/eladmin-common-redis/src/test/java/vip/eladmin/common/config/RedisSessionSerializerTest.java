package vip.eladmin.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.RedisSerializer;
import tools.jackson.databind.JsonNode;
import vip.eladmin.common.model.OnlineSession;
import vip.eladmin.common.model.OnlineUserDto;
import vip.eladmin.common.utils.JsonUtils;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 验证 Jackson 3 Redis 序列化结果与 Gateway 响应式文本读取之间的契约一致性
 */
class RedisSessionSerializerTest {

    @Test
    void onlineSessionRoundTripAndGatewayJsonRead() {
        RedisSerializer<Object> serializer = RedisConfiguration.createJsonRedisSerializer();
        OnlineUserDto user = new OnlineUserDto(
                "admin:abc123", "admin", "管理员", "研发部", "Chrome", "127.0.0.1", "内网IP", new Date());
        OnlineSession session = new OnlineSession(user, "sha256-hash-value", 1L);

        byte[] serialized = serializer.serialize(session);
        assertNotNull(serialized);

        // 1. 验证常规服务通过 RedisSerializer 反序列化一致
        Object restored = serializer.deserialize(serialized);
        OnlineSession restoredSession = assertInstanceOf(OnlineSession.class, restored);
        assertEquals("sha256-hash-value", restoredSession.getTokenHash());
        assertEquals(1L, restoredSession.getUserId());

        // 2. 验证 Gateway 通过 ReactiveStringRedisTemplate 读取 JSON 文本可正确提取 tokenHash
        String rawJson = new String(serialized, StandardCharsets.UTF_8);
        JsonNode root = JsonUtils.readTree(rawJson);
        JsonNode payload = (root != null && root.isArray() && root.size() >= 2) ? root.get(1) : root;
        assertNotNull(payload);
        assertNotNull(payload.get("tokenHash"));
        assertEquals("sha256-hash-value", payload.get("tokenHash").asString());
    }
}
