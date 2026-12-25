package ru.zhendozzz.tgbot.messageStatBot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlacklistEntry;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Проверка чёрного списка только в чате попутчиков и в личных сообщениях боту.
 * При совпадении отвечает на сообщение ссылкой на жалобу.
 */
@Service
@Order(50)
@Slf4j
public class BlacklistNotifyService implements NeedProcessMessage {

    @Value("${telegram.bot.username:}")
    private String botUsername;

    private final SettingsService settingsService;
    private final BlacklistService blacklistService;
    private final MessageExecutor messageExecutor;

    public BlacklistNotifyService(SettingsService settingsService,
                                  BlacklistService blacklistService,
                                  MessageExecutor messageExecutor) {
        this.settingsService = settingsService;
        this.blacklistService = blacklistService;
        this.messageExecutor = messageExecutor;
    }

    @Override
    public void processMessage(MessageDTO messageDTO, Update update) {
        if (messageDTO.isServiceMessage() || update == null) {
            return;
        }
        Message message = update.getMessage() != null
                ? update.getMessage()
                : update.getEditedMessage();
        if (message == null || message.getChat() == null) {
            return;
        }
        Chat chat = message.getChat();
        boolean privateChat = "private".equals(chat.getType());
        boolean tripChat = false;
        if (!privateChat) {
            String tripChannelId = settingsService.findTripChannelId();
            tripChat = tripChannelId != null
                    && tripChannelId.equals(String.valueOf(messageDTO.getChatId()));
        }
        if (!privateChat && !tripChat) {
            return;
        }
        if (message.getFrom() != null && Boolean.TRUE.equals(message.getFrom().getIsBot())) {
            return;
        }

        String senderId = Objects.isNull(messageDTO.getUserId())
                ? null : String.valueOf(messageDTO.getUserId());
        String text = Objects.toString(messageDTO.getUserText(), "");
        if (text.isBlank() && message.getCaption() != null) {
            text = message.getCaption();
        }
        List<BlacklistEntry> matches = blacklistService.findMatches(senderId, text);
        if (matches.isEmpty()) {
            return;
        }
        String reply = formatReply(matches);
        if (reply.isBlank()) {
            return;
        }
        messageExecutor.sendMessage(messageDTO.getChatId(), reply, messageDTO.getMessageId());
    }

    String formatReply(List<BlacklistEntry> matches) {
        Set<String> details = new LinkedHashSet<>();
        Set<Long> feedbackIds = new LinkedHashSet<>();
        for (BlacklistEntry entry : matches) {
            if (entry.getFeedbackId() != null) {
                feedbackIds.add(entry.getFeedbackId());
            }
            if (entry.getTargetUserId() != null && !entry.getTargetUserId().isBlank()) {
                details.add("пользователь " + entry.getTargetUserId());
            }
            if (entry.getPhone() != null && !entry.getPhone().isBlank()) {
                details.add("телефон " + entry.getPhone());
            }
            if (entry.getCarNumber() != null && !entry.getCarNumber().isBlank()) {
                details.add("машина " + entry.getCarNumber());
            }
        }
        if (feedbackIds.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder("⚠️ Человек на доске позора.\n");
        if (!details.isEmpty()) {
            text.append("Совпадение: ").append(String.join(", ", details)).append("\n");
        }
        text.append("Жалобы:\n");
        for (Long feedbackId : feedbackIds) {
            text.append(FeedbackService.FEEDBACK_URL).append(feedbackId).append("\n");
        }
        text.append("Доска позора: ").append(boardUrl());
        return text.toString().trim();
    }

    private String boardUrl() {
        String bot = Objects.toString(botUsername, "").replace("@", "");
        return bot.isBlank()
                ? BlacklistService.BOARD_URL
                : "https://t.me/" + bot + "?startapp=blacklist";
    }
}
