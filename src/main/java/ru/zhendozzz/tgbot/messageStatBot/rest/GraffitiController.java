package ru.zhendozzz.tgbot.messageStatBot.rest;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import ru.zhendozzz.tgbot.messageStatBot.config.AdminAuthGuard;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.GraffitiService;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/** Мини-игра «Граффити»: рисование на canvas и отправка картинки в Telegram. */
@Controller
@RequestMapping("/app/graffiti")
@Slf4j
public class GraffitiController {

    private final CurrentUserService currentUserService;
    private final GraffitiService graffitiService;
    private final AdminAuthGuard adminAuthGuard;

    public GraffitiController(CurrentUserService currentUserService,
                              GraffitiService graffitiService,
                              AdminAuthGuard adminAuthGuard) {
        this.currentUserService = currentUserService;
        this.graffitiService = graffitiService;
        this.adminAuthGuard = adminAuthGuard;
    }

    @GetMapping
    public String page(HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        String userId = currentUserService.idAsString(request);
        if (Objects.isNull(userId)) {
            adminAuthGuard.writeBootstrap(response);
            return null;
        }
        String launchChatId = launchChatId(currentUserService.startParam(request));
        model.addAttribute("launchChatId", launchChatId);
        model.addAttribute("launchLabel", graffitiService.chatName(launchChatId));
        return "graffiti";
    }

    @PostMapping("/send")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> send(@RequestBody GraffitiSendRequest body,
                                                     HttpServletRequest request) {
        Long userId = currentUserService.id(request);
        if (Objects.isNull(userId)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Нужен вход через Telegram"));
        }
        try {
            String launchChatId = launchChatId(currentUserService.startParam(request));
            graffitiService.send(body.image, launchChatId, userId, currentUserService.displayName(request));
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (GraffitiService.GraffitiException e) {
            return ResponseEntity.status(e.getStatus())
                    .body(Map.of("error", Objects.toString(e.getMessage(), "Ошибка")));
        } catch (Exception e) {
            log.warn("graffiti: не удалось отправить рисунок: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Не удалось отправить рисунок"));
        }
    }

    /**
     * {@code start_param} приходит из подписанного initData, поэтому чат запуска
     * нельзя подменить в теле запроса. Меню без параметра работает только в ЛС.
     */
    static String launchChatId(String startParam) {
        if (Objects.isNull(startParam) || !startParam.startsWith("graffiti_")) {
            return "dm";
        }
        String value = startParam.substring("graffiti_".length()).trim();
        if ("dm".equalsIgnoreCase(value)) {
            return "dm";
        }
        if (value.startsWith("-") && value.length() > 1
                && value.substring(1).chars().allMatch(Character::isDigit)) {
            return value;
        }
        return "dm";
    }

    public static class GraffitiSendRequest {
        public String image;
    }
}
