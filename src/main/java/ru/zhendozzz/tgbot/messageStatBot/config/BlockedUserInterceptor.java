package ru.zhendozzz.tgbot.messageStatBot.config;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.HtmlUtils;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlockedUser;
import ru.zhendozzz.tgbot.messageStatBot.service.BlockedUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.util.AccessConstants;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.PrintWriter;

/** Не пускает глобально заблокированных пользователей в Mini App. */
@Component
public class BlockedUserInterceptor implements HandlerInterceptor {

    private final BlockedUserService blockedUserService;
    private final CurrentUserService currentUserService;

    public BlockedUserInterceptor(BlockedUserService blockedUserService,
                                  CurrentUserService currentUserService) {
        this.blockedUserService = blockedUserService;
        this.currentUserService = currentUserService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String userId = currentUserService.idAsString(request);
        if (userId == null || String.valueOf(AccessConstants.SUPER_ADMIN_ID).equals(userId)) {
            return true;
        }
        BlockedUser blocked = blockedUserService.find(userId);
        if (blocked == null) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/html;charset=UTF-8");
        String reason = blocked.getReason() == null || blocked.getReason().isBlank()
                ? "Доступ к мини-приложению заблокирован."
                : blocked.getReason();
        try (PrintWriter writer = response.getWriter()) {
            writer.write("<!DOCTYPE html><html lang=\"ru\"><head><meta charset=\"UTF-8\">"
                    + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">"
                    + "<title>Доступ заблокирован</title></head>"
                    + "<body style=\"font-family:system-ui,sans-serif;padding:32px;text-align:center\">"
                    + "<h1>Доступ заблокирован</h1><p>"
                    + HtmlUtils.htmlEscape(reason)
                    + "</p><p style=\"color:#777\">Обратитесь к администратору.</p>"
                    + "</body></html>");
        }
        return false;
    }
}
