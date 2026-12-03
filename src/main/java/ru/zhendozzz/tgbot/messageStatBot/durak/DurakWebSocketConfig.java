package ru.zhendozzz.tgbot.messageStatBot.durak;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** Подключает WebSocket-стол дурака по адресу {@code /ws/durak}. */
@Configuration
@EnableWebSocket
public class DurakWebSocketConfig implements WebSocketConfigurer {

    private final DurakWebSocketHandler handler;
    private final DurakHandshakeInterceptor handshakeInterceptor;

    public DurakWebSocketConfig(
            DurakWebSocketHandler handler,
            DurakHandshakeInterceptor handshakeInterceptor
    ) {
        this.handler = handler;
        this.handshakeInterceptor = handshakeInterceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/durak")
                .addInterceptors(handshakeInterceptor)
                .setAllowedOriginPatterns("*");
    }
}
