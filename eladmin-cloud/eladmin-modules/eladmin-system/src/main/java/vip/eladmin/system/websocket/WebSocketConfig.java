package vip.eladmin.system.websocket;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.web.socket.server.standard.ServerEndpointExporter;
import vip.eladmin.common.constant.SecurityConstants;
import vip.eladmin.common.model.WebSocketEvent;
import vip.eladmin.common.utils.JsonUtils;
import java.nio.charset.StandardCharsets;

/**
 * WebSocket 端点导出与 Redis Pub/Sub 订阅容器配置
 */
@Slf4j
@Configuration
public class WebSocketConfig {

    @Bean
    public ServerEndpointExporter serverEndpointExporter() {
        return new ServerEndpointExporter();
    }

    @Bean
    public RedisMessageListenerContainer wsRedisMessageListenerContainer(RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        MessageListener listener = (Message message, byte[] pattern) -> {
            try {
                String payload = new String(message.getBody(), StandardCharsets.UTF_8);
                WebSocketEvent event = JsonUtils.fromJson(payload, WebSocketEvent.class);
                WebSocketBroadcaster.dispatchLocal(event);
            } catch (Exception e) {
                log.warn("消费 WebSocket Redis 广播事件失败: {}", e.getMessage());
            }
        };
        container.addMessageListener(listener, new ChannelTopic(SecurityConstants.WS_EVENT_CHANNEL));
        return container;
    }
}
