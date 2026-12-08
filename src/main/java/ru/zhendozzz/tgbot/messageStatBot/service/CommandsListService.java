package ru.zhendozzz.tgbot.messageStatBot.service;

import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatAction;
import ru.zhendozzz.tgbot.messageStatBot.entity.CustomCommand;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** {@code .команды} — список статических, действий чата и оплаченных кастомных команд. */
@Service
public class CommandsListService implements CommandExecutable {

    private static final int CHUNK_LIMIT = 3500;
    /** Команды, которые обычным участникам не показываем. */
    private static final Set<BotCommands> ADMIN_ONLY = EnumSet.of(
            BotCommands.BAN,
            BotCommands.ADD_WORD,
            BotCommands.QUIZ,
            BotCommands.STICKER,
            BotCommands.MARRIAGE);

    private final MessageExecutor messageExecutor;
    private final ChatActionService chatActionService;
    private final CustomCommandService customCommandService;
    private final ChatAdminService chatAdminService;

    public CommandsListService(MessageExecutor messageExecutor,
                               ChatActionService chatActionService,
                               CustomCommandService customCommandService,
                               ChatAdminService chatAdminService) {
        this.messageExecutor = messageExecutor;
        this.chatActionService = chatActionService;
        this.customCommandService = customCommandService;
        this.chatAdminService = chatAdminService;
    }

    @Override
    public void executeCommand(MessageDTO messageDTO, Update update) {
        if (Objects.isNull(messageDTO) || Objects.isNull(messageDTO.getChatId())
                || Objects.isNull(messageDTO.getUserText())
                || !startsWithCommand(messageDTO.getUserText().trim(), BotCommands.COMMANDS.getCommand())) {
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add("Доступные команды:");
        boolean admin = chatAdminService.isAdmin(messageDTO.getChatId(), messageDTO.getUserId());
        for (BotCommands command : BotCommands.values()) {
            if (!admin && ADMIN_ONLY.contains(command)) {
                continue;
            }
            String explainer = Objects.toString(command.getExplainer(), "").trim();
            lines.add(command.getCommand() + (explainer.isEmpty() ? "" : " — " + explainer));
        }

        List<ChatAction> actions = chatActionService.findAll(String.valueOf(messageDTO.getChatId()));
        if (!actions.isEmpty()) {
            lines.add("");
            lines.add("Действия чата:");
            for (ChatAction action : actions) {
                lines.add("." + action.getActionName() + " — " + action.getPastForm());
            }
        }

        List<CustomCommand> custom = customCommandService.findAll(
                String.valueOf(messageDTO.getChatId()), String.valueOf(messageDTO.getUserId()));
        if (!custom.isEmpty()) {
            lines.add("");
            lines.add("Кастомные команды:");
            for (CustomCommand command : custom) {
                lines.add("." + command.getCommandName());
            }
        }

        for (String chunk : chunks(lines)) {
            messageExecutor.sendMessage(messageDTO.getChatId(), chunk);
        }
        messageExecutor.deleteMessage(messageDTO.getChatId(), messageDTO.getMessageId());
    }

    private List<String> chunks(List<String> lines) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : lines) {
            if (current.length() > 0 && current.length() + line.length() + 1 > CHUNK_LIMIT) {
                result.add(current.toString());
                current.setLength(0);
            }
            current.append(line).append('\n');
        }
        if (current.length() > 0) {
            result.add(current.toString());
        }
        return result;
    }

    private boolean startsWithCommand(String text, String command) {
        if (!text.regionMatches(true, 0, command, 0, command.length())) {
            return false;
        }
        if (text.length() == command.length()) {
            return true;
        }
        char next = text.charAt(command.length());
        return Character.isWhitespace(next) || next == '@';
    }
}
