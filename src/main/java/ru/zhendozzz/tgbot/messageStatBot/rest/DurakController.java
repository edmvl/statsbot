package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import ru.zhendozzz.tgbot.messageStatBot.config.AdminAuthGuard;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;

/**
 * Страница дурака. Сама игра идёт по WebSocket {@code /ws/durak}; здесь только
 * проверка Telegram-пользователя и имя бота для кнопки «Пригласить в чат».
 */
@Controller
@RequestMapping("/app/durak")
public class DurakController {

    private final CurrentUserService currentUserService;

    @Value("${telegram.bot.username}")
    private String botUsername;

    public DurakController(CurrentUserService currentUserService) {
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String durak(HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        String userId = currentUserService.idAsString(request);
        if (Objects.isNull(userId)) {
            AdminAuthGuard.writeBootstrap(response);
            return null;
        }
        model.addAttribute("botUsername", Objects.toString(botUsername, "").replace("@", ""));
        return "durak";
    }
}
