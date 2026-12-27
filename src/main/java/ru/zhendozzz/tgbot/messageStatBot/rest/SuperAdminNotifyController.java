package ru.zhendozzz.tgbot.messageStatBot.rest;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.zhendozzz.tgbot.messageStatBot.config.NotifyProperties;
import ru.zhendozzz.tgbot.messageStatBot.dto.ApiResponse;
import ru.zhendozzz.tgbot.messageStatBot.dto.NotifyRequest;
import ru.zhendozzz.tgbot.messageStatBot.dto.TgDeleteRequest;
import ru.zhendozzz.tgbot.messageStatBot.dto.TgMessage;
import ru.zhendozzz.tgbot.messageStatBot.dto.TripEditRequest;
import ru.zhendozzz.tgbot.messageStatBot.dto.TripPostRequest;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.EditMessageResult;
import ru.zhendozzz.tgbot.messageStatBot.service.SuperAdminNotifyService;
import ru.zhendozzz.tgbot.messageStatBot.service.TripChannelNotifyService;

import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * Приём уведомлений от VK-бота (srv1) и отправка их супер-админу в Telegram.
 * Доступ только с доверенных IP (nginx прокидывает X-Real-IP) и, если задан,
 * с заголовком X-Notify-Token.
 */
@Slf4j
@RestController
@RequestMapping("/api/notify")
public class SuperAdminNotifyController {

    private static final int MAX_TEXT_LENGTH = 1_000;
    private static final String SCREEN_NAME_PATTERN = "[A-Za-z0-9._-]{1,64}";

    private final NotifyProperties notifyProperties;
    private final SuperAdminNotifyService notifyService;
    private final TripChannelNotifyService tripChannelNotifyService;

    public SuperAdminNotifyController(
            NotifyProperties notifyProperties,
            SuperAdminNotifyService notifyService,
            TripChannelNotifyService tripChannelNotifyService
    ) {
        this.notifyProperties = notifyProperties;
        this.notifyService = notifyService;
        this.tripChannelNotifyService = tripChannelNotifyService;
    }

    /**
     * Страница-переходник: пробует открыть приложение VK по deep link,
     * иначе оставляет ссылку на веб-версию. Нужна потому, что Telegram
     * открывает HTTPS-кнопки во встроенном браузере, а не в приложении.
     */
    @GetMapping(value = "/open", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> open() {
        String screenName = notifyProperties.getVkScreenName();
        if (screenName == null || !screenName.matches(SCREEN_NAME_PATTERN)) {
            screenName = "urmarytrip";
        }
        String webUrl = "https://vk.com/" + screenName + "/settings/requests";
        String appPath = "vk.com/" + screenName + "/settings/requests";
        String html = "<!doctype html><html lang=\"ru\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>Открыть заявки</title></head><body style=\"font-family:system-ui;padding:24px\">"
                + "<p>Открываем приложение VK…</p>"
                + "<p><a href=\"" + webUrl + "\">Открыть в браузере</a></p>"
                + "<script>"
                + "var app=\"vk://" + appPath + "\";"
                + "var web=\"" + webUrl + "\";"
                + "if(/Android/i.test(navigator.userAgent||\"\")){"
                + "app=\"intent://" + appPath + "#Intent;scheme=https;package=com.vkontakte.android;end\";}"
                + "try{window.location.replace(app);}catch(e){}"
                + "setTimeout(function(){window.location.replace(web);},1500);"
                + "</script></body></html>";
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    @PostMapping("/trip-post")
    public ResponseEntity<Map<String, Object>> tripPost(
            @RequestBody TripPostRequest request,
            HttpServletRequest httpRequest
    ) {
        if (!isAllowed(httpRequest)) {
            log.warn("notify: отказ доступа к пересылке поста с ip={}", clientIp(httpRequest));
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("success", false, "message", "forbidden"));
        }
        String text = request == null ? null : request.getText();
        if (!StringUtils.hasText(text) || text.length() > 4_000) {
            return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "invalid text"));
        }
        try {
            TgMessage message = tripChannelNotifyService.send(text.trim());
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "chatId", message.chatId(),
                    "messageId", message.messageId()));
        } catch (IllegalStateException e) {
            log.warn("notify: канал поездок недоступен: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("success", false, "message", e.getMessage()));
        } catch (Exception e) {
            log.error("notify: не удалось переслать пост в канал поездок: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("success", false, "message", "telegram error"));
        }
    }

    @PostMapping("/trip-edit")
    public ResponseEntity<Map<String, Object>> tripEdit(
            @RequestBody TripEditRequest request,
            HttpServletRequest httpRequest
    ) {
        if (!isAllowed(httpRequest)) {
            log.warn("notify: отказ доступа к редактированию поста с ip={}", clientIp(httpRequest));
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("success", false, "message", "forbidden"));
        }
        if (request == null || request.getChatId() == 0 || request.getMessageId() == 0) {
            return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "invalid message"));
        }
        String text = request.getText();
        if (!StringUtils.hasText(text) || text.length() > 4_000) {
            return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "invalid text"));
        }
        try {
            EditMessageResult result = tripChannelNotifyService.edit(
                    request.getChatId(), request.getMessageId(), text.trim());
            if (result == EditMessageResult.NOT_FOUND) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("success", false, "message", "message not found"));
            }
            if (result == EditMessageResult.FAILED) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Map.of("success", false, "message", "telegram error"));
            }
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "chatId", request.getChatId(),
                    "messageId", request.getMessageId()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", e.getMessage()));
        } catch (Exception e) {
            log.error("notify: не удалось отредактировать пост в канале поездок: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("success", false, "message", "telegram error"));
        }
    }

    @PostMapping("/tg-delete")
    public ResponseEntity<Map<String, Object>> tgDelete(
            @RequestBody TgDeleteRequest request,
            HttpServletRequest httpRequest
    ) {
        if (!isAllowed(httpRequest)) {
            log.warn("notify: отказ доступа к удалению сообщения с ip={}", clientIp(httpRequest));
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("success", false, "message", "forbidden"));
        }
        if (request == null || request.getChatId() == 0 || request.getMessageId() == 0) {
            return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", "invalid message"));
        }
        try {
            tripChannelNotifyService.delete(request.getChatId(), request.getMessageId());
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("success", false, "message", e.getMessage()));
        } catch (Exception e) {
            log.error("notify: не удалось удалить сообщение из Telegram: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("success", false, "message", "telegram error"));
        }
    }

    @PostMapping("/superadmin")
    public ResponseEntity<ApiResponse> notifySuperAdmin(
            @RequestBody NotifyRequest request,
            HttpServletRequest httpRequest
    ) {
        if (!isAllowed(httpRequest)) {
            log.warn("notify: отказ доступа с ip={}", clientIp(httpRequest));
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ApiResponse(false, "forbidden"));
        }

        String text = request == null ? null : request.getText();
        if (!StringUtils.hasText(text) || text.length() > MAX_TEXT_LENGTH) {
            return ResponseEntity.badRequest()
                    .body(new ApiResponse(false, "invalid text"));
        }

        String url = request.getUrl();
        if (StringUtils.hasText(url) && !isVkUrl(url)) {
            return ResponseEntity.badRequest()
                    .body(new ApiResponse(false, "invalid url"));
        }

        try {
            notifyService.send(text, url, request.getButtonText());
        } catch (Exception e) {
            log.error("notify: не удалось отправить сообщение супер-админу: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new ApiResponse(false, "telegram error"));
        }
        return ResponseEntity.ok(new ApiResponse(true, "sent"));
    }

    private boolean isAllowed(HttpServletRequest request) {
        String ip = clientIp(request);
        if (notifyProperties.getAllowedIps() == null
                || !notifyProperties.getAllowedIps().contains(ip)) {
            return false;
        }

        String expectedToken = notifyProperties.getServiceToken();
        if (!StringUtils.hasText(expectedToken)) {
            return true;
        }

        String actualToken = request.getHeader("X-Notify-Token");
        return actualToken != null && MessageDigest.isEqual(
                actualToken.getBytes(StandardCharsets.UTF_8),
                expectedToken.getBytes(StandardCharsets.UTF_8));
    }

    private static String clientIp(HttpServletRequest request) {
        String realIp = request.getHeader("X-Real-IP");
        return StringUtils.hasText(realIp) ? realIp : request.getRemoteAddr();
    }

    private boolean isVkUrl(String url) {
        return url.startsWith("https://vk.com/") || url.startsWith("https://www.vk.com/")
                || url.startsWith("https://vk.ru/") || url.startsWith("https://www.vk.ru/")
                || url.equals(notifyProperties.getOpenUrl());
    }
}
