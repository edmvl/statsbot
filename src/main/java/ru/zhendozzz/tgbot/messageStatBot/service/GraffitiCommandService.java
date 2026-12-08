package ru.zhendozzz.tgbot.messageStatBot.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;

import java.util.List;
import java.util.Objects;

/**
 * {@code .граффити} — первая точка входа: бот присылает кнопку, которая открывает
 * Mini App с {@code start_param=graffiti_<chatId>}. Дальше рисунок можно отправить
 * только в этот чат.
 */
@Service
public class GraffitiCommandService implements CommandExecutable {

    private final MessageExecutor messageExecutor;

    @Value("${telegram.bot.username}")
    private String botUsername;

    public GraffitiCommandService(MessageExecutor messageExecutor) {
        this.messageExecutor = messageExecutor;
    }

    @Override
    public void executeCommand(MessageDTO messageDTO, Update update) {
        if (Objects.isNull(messageDTO) || Objects.isNull(messageDTO.getUserText())
                || Objects.isNull(messageDTO.getChatId())
                || !startsWithCommand(messageDTO.getUserText().trim(),
                        BotCommands.GRAFFITI.getCommand())) {
            return;
        }
        String launch = messageDTO.getChatId() < 0
                ? String.valueOf(messageDTO.getChatId())
                : "dm";
        String url = "https://t.me/" + botName() + "?startapp=graffiti_" + launch;

        InlineKeyboardButton button = new InlineKeyboardButton();
        button.setText("Нарисовать свое граффити");
        button.setUrl(url);
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        markup.setKeyboard(List.of(List.of(button)));

        SendMessage message = new SendMessage();
        message.setChatId(messageDTO.getChatId());
        message.setText("🎨 Граффити\nНажмите кнопку, чтобы открыть редактор.");
        message.setReplyMarkup(markup);
        messageExecutor.sendMessage(message);
    }

    private String botName() {
        return Objects.toString(botUsername, "").replace("@", "");
    }

    private boolean startsWithCommand(String text, String command) {
        if (Objects.isNull(text) || !text.regionMatches(true, 0, command, 0, command.length())) {
            return false;
        }
        if (text.length() == command.length()) {
            return true;
        }
        char next = text.charAt(command.length());
        return Character.isWhitespace(next) || next == '@';
    }
}
