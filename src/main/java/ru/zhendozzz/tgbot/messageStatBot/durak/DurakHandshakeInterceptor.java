package ru.zhendozzz.tgbot.messageStatBot.durak;

import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import ru.zhendozzz.tgbot.messageStatBot.service.BlockedUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.TelegramWebAppAuthService;
import ru.zhendozzz.tgbot.messageStatBot.util.AccessConstants;
import ru.zhendozzz.tgbot.messageStatBot.util.TelegramRequest;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * Авторизация WebSocket по тому же подписанному {@code initData}, что и страницы:
 * id игрока берём только из проверенной подписи, а не из query.
 */
@Component
public class DurakHandshakeInterceptor implements HandshakeInterceptor {

    private final TelegramWebAppAuthService authService;
    private final BlockedUserService blockedUserService;

    public DurakHandshakeInterceptor(TelegramWebAppAuthService authService,
                                     BlockedUserService blockedUserService) {
        this.authService = authService;
        this.blockedUserService = blockedUserService;
    }

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes
    ) {
        if (!(request instanceof ServletServerHttpRequest)) {
            return false;
        }
        HttpServletRequest servletRequest = ((ServletServerHttpRequest) request).getServletRequest();
        String initData = TelegramRequest.initData(servletRequest);
        Long userId = authService.getVerifiedUserId(initData);
        if (userId == null) {
            return false;
        }
        if (!AccessConstants.SUPER_ADMIN_ID.equals(userId)
                && blockedUserService.isBlocked(String.valueOf(userId))) {
            return false;
        }
        attributes.put(DurakWebSocketHandler.USER_ID_ATTRIBUTE, String.valueOf(userId));
        return true;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception
    ) {
        // ничего делать не нужно
    }
}
