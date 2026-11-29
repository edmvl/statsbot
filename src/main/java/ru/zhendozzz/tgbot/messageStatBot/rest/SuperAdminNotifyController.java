package ru.zhendozzz.tgbot.messageStatBot.rest;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.zhendozzz.tgbot.messageStatBot.config.NotifyProperties;
import ru.zhendozzz.tgbot.messageStatBot.dto.ApiResponse;
import ru.zhendozzz.tgbot.messageStatBot.dto.NotifyRequest;
import ru.zhendozzz.tgbot.messageStatBot.service.SuperAdminNotifyService;

import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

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

    private final NotifyProperties notifyProperties;
    private final SuperAdminNotifyService notifyService;

    public SuperAdminNotifyController(
            NotifyProperties notifyProperties,
            SuperAdminNotifyService notifyService
    ) {
        this.notifyProperties = notifyProperties;
        this.notifyService = notifyService;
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

    private static boolean isVkUrl(String url) {
        return url.startsWith("https://vk.com/") || url.startsWith("https://www.vk.com/")
                || url.startsWith("https://vk.ru/") || url.startsWith("https://www.vk.ru/");
    }
}
