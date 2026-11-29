package ru.zhendozzz.tgbot.messageStatBot.service;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.util.AccessConstants;

import java.util.List;

/**
 * Отправка сервисных уведомлений супер-админу (не от имени пользователя).
 */
@Service
public class SuperAdminNotifyService {

    private final MessageExecutor messageExecutor;

    public SuperAdminNotifyService(MessageExecutor messageExecutor) {
        this.messageExecutor = messageExecutor;
    }

    public void send(String text, String url, String buttonText) {
        SendMessage message = new SendMessage();
        message.setChatId(String.valueOf(AccessConstants.SUPER_ADMIN_ID));
        message.setText(text);
        message.setDisableWebPagePreview(true);

        if (StringUtils.hasText(url)) {
            InlineKeyboardButton button = new InlineKeyboardButton();
            button.setText(StringUtils.hasText(buttonText) ? buttonText : "Открыть");
            button.setUrl(url);

            InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
            markup.setKeyboard(List.of(List.of(button)));
            message.setReplyMarkup(markup);
        }

        messageExecutor.sendMessage(message);
    }
}
