package ru.zhendozzz.tgbot.messageStatBot.service;

import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

@Service
public class HelpService implements CommandExecutable {
    private final MessageExecutor messageExecutor;
    private final ChatAdminService chatAdminService;

    public HelpService(MessageExecutor messageExecutor, ChatAdminService chatAdminService) {
        this.messageExecutor = messageExecutor;
        this.chatAdminService = chatAdminService;
    }

    @Override
    public void executeCommand(MessageDTO messageDTO, Update update) {
        if (messageDTO.getUserText().equals(BotCommands.START_COMMAND.getCommand())) {
            final String eof = "\n";
            StringBuilder message = new StringBuilder();
            if (messageDTO.getChatId() < 0) {
                messageExecutor.deleteMessage(messageDTO.getChatId(), messageDTO.getMessageId());
                boolean admin = chatAdminService.isAdmin(messageDTO.getChatId(), messageDTO.getUserId());
                message.append("Привет, вот что я пока умею:").append(eof);
                message.append(BotCommands.REMINDER.getCommand()).append(" : ").append(BotCommands.REMINDER.getExplainer()).append(eof);
                message.append(BotCommands.REMOVE_REMINDER.getCommand()).append(" : ").append(BotCommands.REMOVE_REMINDER.getExplainer()).append(eof);
                if (admin) {
                    message.append(BotCommands.QUIZ.getCommand()).append(" : ").append(BotCommands.QUIZ.getExplainer()).append(eof);
                }
                message.append(BotCommands.STATUS.getCommand()).append(" : ").append(BotCommands.STATUS.getExplainer()).append(eof);
                if (admin) {
                    message.append(BotCommands.STICKER.getCommand()).append(" : ").append(BotCommands.STICKER.getExplainer()).append(eof);
                    message.append(BotCommands.MARRIAGE.getCommand()).append(" : ").append(BotCommands.MARRIAGE.getExplainer()).append(eof);
                }
                message.append(BotCommands.DIVORCE.getCommand()).append(" : ").append(BotCommands.DIVORCE.getExplainer()).append(eof);
                message.append(BotCommands.COMMANDS.getCommand()).append(" : ").append(BotCommands.COMMANDS.getExplainer()).append(eof);
                message.append(BotCommands.ADD_CUSTOM_COMMAND.getCommand()).append(" : ").append(BotCommands.ADD_CUSTOM_COMMAND.getExplainer()).append(eof);
                message.append(BotCommands.DELETE_MY_MESSAGES.getCommand()).append(" : ").append(BotCommands.DELETE_MY_MESSAGES.getExplainer()).append(eof);
                message.append(BotCommands.GRAFFITI.getCommand()).append(" : ").append(BotCommands.GRAFFITI.getExplainer()).append(eof);
                message.append("Действия (.погладить и др.) : если настроены в настройках чата — укажите @ник или ответьте на сообщение").append(eof);
            } else {
                message.append("Для начала нажмите кнопку Меню").append(eof);
            }
            SendMessage sendMessage = new SendMessage();
            sendMessage.setChatId(messageDTO.getChatId());
            sendMessage.setText(message.toString());
            messageExecutor.sendMessage(sendMessage);
        }
    }
}
