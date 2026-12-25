package ru.zhendozzz.tgbot.messageStatBot.rest;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import ru.zhendozzz.tgbot.messageStatBot.config.AdminAuthGuard;
import ru.zhendozzz.tgbot.messageStatBot.service.BlacklistAnnouncementService;
import ru.zhendozzz.tgbot.messageStatBot.service.BlacklistService;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Внесение данных обращения в чёрный список — админ канала поездок или супер-админ. */
@Controller
@Slf4j
public class BlacklistController {

    private final BlacklistService blacklistService;
    private final BlacklistAnnouncementService announcementService;
    private final AdminAuthGuard adminAuthGuard;
    private final CurrentUserService currentUserService;

    public BlacklistController(BlacklistService blacklistService,
                               BlacklistAnnouncementService announcementService,
                               AdminAuthGuard adminAuthGuard,
                               CurrentUserService currentUserService) {
        this.blacklistService = blacklistService;
        this.announcementService = announcementService;
        this.adminAuthGuard = adminAuthGuard;
        this.currentUserService = currentUserService;
    }

    /** Публичная доска позора: доступна любому пользователю, открывшему её из Telegram. */
    @GetMapping("/app/blacklist")
    public String board(HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        if (!adminAuthGuard.allowAnyTelegram(request, response)) {
            return null;
        }
        model.addAttribute("entries", blacklistService.findAll());
        return "blacklist";
    }

    @PostMapping("/app/feedback-chat/{id}/blacklist")
    public String addToBlacklist(
            @PathVariable("id") Long feedbackId,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        if (!adminAuthGuard.allow(request, httpServletResponse, true)) {
            return null;
        }
        String adminId = currentUserService.idAsString(request);
        if (adminId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        try {
            boolean added = blacklistService.addFromFeedback(feedbackId, adminId);
            if (added) {
                try {
                    announcementService.announce(feedbackId);
                } catch (RuntimeException e) {
                    log.warn("Не удалось отправить анонс доски позора по обращению {}: {}",
                            feedbackId, e.getMessage());
                }
            }
        } catch (IllegalArgumentException e) {
            httpServletResponse.sendError(HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
            return null;
        }
        httpServletResponse.sendRedirect("/app/feedback-chat/" + feedbackId);
        return null;
    }
}
