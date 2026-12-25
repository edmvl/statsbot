package ru.zhendozzz.tgbot.messageStatBot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ru.zhendozzz.tgbot.messageStatBot.entity.FeedBack;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.FeedBackRepo;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Сообщение в чат попутчиков после добавления данных на доску позора. */
@Service
@Slf4j
public class BlacklistAnnouncementService {

    @Value("${telegram.bot.username:}")
    private String botUsername;

    private final SettingsService settingsService;
    private final MessageExecutor messageExecutor;
    private final FeedBackRepo feedBackRepo;

    public BlacklistAnnouncementService(SettingsService settingsService,
                                        MessageExecutor messageExecutor,
                                        FeedBackRepo feedBackRepo) {
        this.settingsService = settingsService;
        this.messageExecutor = messageExecutor;
        this.feedBackRepo = feedBackRepo;
    }

    /** Отправляет в чат попутчиков карточку добавленного человека. */
    public void announce(Long feedbackId) {
        String tripChatId = settingsService.findTripChannelId();
        if (tripChatId == null || tripChatId.isBlank()) {
            return;
        }
        FeedBack feedback = feedBackRepo.findById(feedbackId).orElse(null);
        if (feedback == null) {
            return;
        }
        String text = buildText(feedback);
        if (text.isBlank()) {
            return;
        }
        messageExecutor.sendMessage(tripChatId, text);
    }

    String buildText(FeedBack feedback) {
        List<String> lines = new ArrayList<>();
        lines.add("☠️ Данные добавлены на доску позора.");
        String target = Objects.toString(feedback.getTargetUserName(), "").trim();
        if (!target.isEmpty()) {
            lines.add("👤 " + target);
        } else if (feedback.getTargetUserId() != null && !feedback.getTargetUserId().isBlank()) {
            lines.add("👤 Пользователь ID " + feedback.getTargetUserId());
        }
        if (feedback.getTargetUserId() != null && !feedback.getTargetUserId().isBlank()
                && !target.isEmpty()) {
            lines.add("🆔 " + feedback.getTargetUserId());
        }
        if (feedback.getPhone() != null && !feedback.getPhone().isBlank()) {
            lines.add("📞 " + feedback.getPhone().trim());
        }
        if (feedback.getCarNumber() != null && !feedback.getCarNumber().isBlank()) {
            lines.add("🚗 " + feedback.getCarNumber().trim());
        }
        lines.add("Проверить можно, отправив номер телефона или машины в личные сообщения боту.");
        lines.add("Доска позора: " + boardUrl());
        lines.add("Жалоба: " + FeedbackService.FEEDBACK_URL + feedback.getId());
        return String.join("\n", lines);
    }

    private String boardUrl() {
        String bot = Objects.toString(botUsername, "").replace("@", "");
        return bot.isBlank()
                ? BlacklistService.BOARD_URL
                : "https://t.me/" + bot + "?startapp=blacklist";
    }
}
