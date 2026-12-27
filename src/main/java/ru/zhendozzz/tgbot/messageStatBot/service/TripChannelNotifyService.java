package ru.zhendozzz.tgbot.messageStatBot.service;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import ru.zhendozzz.tgbot.messageStatBot.dto.TgMessage;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.EditMessageResult;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

/**
 * Пересылка постов в «канал поездок» (chat_settings.trip_channel=true) и удаление сообщений.
 */
@Service
public class TripChannelNotifyService {

    private final MessageExecutor messageExecutor;
    private final SettingsService settingsService;

    public TripChannelNotifyService(MessageExecutor messageExecutor, SettingsService settingsService) {
        this.messageExecutor = messageExecutor;
        this.settingsService = settingsService;
    }

    public TgMessage send(String text) {
        String chatId = settingsService.findTripChannelId();
        if (!StringUtils.hasText(chatId)) {
            throw new IllegalStateException("канал поездок не настроен");
        }
        Integer messageId = messageExecutor.sendMessage(chatId, text);
        if (messageId == null) {
            throw new IllegalStateException("Telegram не подтвердил отправку");
        }
        return new TgMessage(Long.parseLong(chatId), messageId);
    }

    public void delete(long chatId, int messageId) {
        String tripChatId = settingsService.findTripChannelId();
        if (!StringUtils.hasText(tripChatId) || Long.parseLong(tripChatId) != chatId) {
            throw new IllegalArgumentException("чат не является каналом поездок");
        }
        messageExecutor.deleteMessage(chatId, messageId);
    }

    /** Меняет текст ранее отправленного поста в канале поездок. */
    public EditMessageResult edit(long chatId, int messageId, String text) {
        String tripChatId = settingsService.findTripChannelId();
        if (!StringUtils.hasText(tripChatId) || Long.parseLong(tripChatId) != chatId) {
            throw new IllegalArgumentException("чат не является каналом поездок");
        }
        return messageExecutor.editMessage(String.valueOf(chatId), messageId, text);
    }
}
