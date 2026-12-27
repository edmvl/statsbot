package ru.zhendozzz.tgbot.messageStatBot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.CustomCommand;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.CustomCommandRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Кастомные команды чата. Создание бесплатное, команда доступна только её автору.
 */
@Slf4j
@Service
public class CustomCommandService implements CommandExecutable {

    private static final int MAX_RESPONSE_LENGTH = 1000;
    private static final Pattern NAME_PATTERN = Pattern.compile("[\\p{L}\\p{N}_-]{1,32}");

    private static final Set<String> RESERVED = Arrays.stream(BotCommands.values())
            .map(BotCommands::getCommand)
            .map(command -> command.replaceFirst("^[./]", ""))
            .map(command -> command.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());

    private final CustomCommandRepo commandRepo;
    private final ChatActionService chatActionService;
    private final MessageExecutor messageExecutor;

    public CustomCommandService(CustomCommandRepo commandRepo,
                                ChatActionService chatActionService,
                                MessageExecutor messageExecutor) {
        this.commandRepo = commandRepo;
        this.chatActionService = chatActionService;
        this.messageExecutor = messageExecutor;
    }

    @Override
    public void executeCommand(MessageDTO messageDTO, Update update) {
        if (Objects.isNull(messageDTO) || Objects.isNull(messageDTO.getChatId())
                || Objects.isNull(messageDTO.getUserText())) {
            return;
        }
        String text = messageDTO.getUserText().trim();
        if (startsWithCommand(text, BotCommands.ADD_CUSTOM_COMMAND.getCommand())) {
            startCreate(messageDTO, text);
            return;
        }
        if (!text.startsWith(".")) {
            return;
        }
        String name = firstToken(text.substring(1));
        if (name.isEmpty()) {
            return;
        }
        commandRepo.findFirstByChatIdAndCommandNameIgnoreCase(String.valueOf(messageDTO.getChatId()), name)
                .filter(command -> Objects.equals(command.getCreatedBy(),
                        String.valueOf(messageDTO.getUserId())))
                .ifPresent(command -> messageExecutor.sendMessage(
                        messageDTO.getChatId(), command.getResponseText(), messageDTO.getMessageId()));
    }

    private void startCreate(MessageDTO messageDTO, String text) {
        String prefix = BotCommands.ADD_CUSTOM_COMMAND.getCommand();
        String rest = text.substring(prefix.length()).trim();
        int space = firstWhitespace(rest);
        if (space < 0) {
            usage(messageDTO);
            return;
        }
        String rawName = rest.substring(0, space);
        String response = rest.substring(space).trim();
        try {
            String name = normalizeName(rawName);
            validateResponse(response);
            validateAvailable(String.valueOf(messageDTO.getChatId()), name);
            CustomCommand command = new CustomCommand();
            command.setChatId(String.valueOf(messageDTO.getChatId()));
            command.setCommandName(name);
            command.setResponseText(response);
            command.setCreatedBy(String.valueOf(messageDTO.getUserId()));
            command.setCreatedAt(LocalDateTime.now());
            commandRepo.save(command);
            messageExecutor.sendMessage(messageDTO.getChatId(),
                    "✅ Команда ." + name + " добавлена.\nВызвать можете только вы: ." + name,
                    messageDTO.getMessageId());
        } catch (IllegalArgumentException e) {
            messageExecutor.sendMessage(messageDTO.getChatId(), e.getMessage(), messageDTO.getMessageId());
        } catch (Exception e) {
            log.error("Не удалось добавить кастомную команду: {}", e.getMessage());
            messageExecutor.sendMessage(messageDTO.getChatId(),
                    "Не удалось добавить команду. Попробуйте позже.", messageDTO.getMessageId());
        }
    }

    private void validateAvailable(String chatId, String name) {
        String chatKey = String.valueOf(chatId);
        if (RESERVED.stream().anyMatch(name::startsWith)) {
            throw new IllegalArgumentException("Это имя занято служебной командой бота.");
        }
        if (chatActionService.exists(chatKey, name)) {
            throw new IllegalArgumentException("Такое действие уже есть в настройках чата.");
        }
        if (commandRepo.existsByChatIdAndCommandNameIgnoreCase(chatKey, name)) {
            throw new IllegalArgumentException("Такая кастомная команда уже существует.");
        }
    }

    private String normalizeName(String rawName) {
        String value = Objects.toString(rawName, "").trim();
        while (value.startsWith(".") || value.startsWith("/")) {
            value = value.substring(1).trim();
        }
        value = value.toLowerCase(Locale.ROOT);
        if (value.isEmpty() || !NAME_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "Имя команды — до 32 букв, цифр, «_» или «-», без пробелов. "
                            + "Например: .добавитькоманду привет Привет!");
        }
        return value;
    }

    private void validateResponse(String response) {
        if (Objects.isNull(response) || response.isBlank()) {
            throw new IllegalArgumentException(
                    "Укажите текст ответа. Например: .добавитькоманду привет Привет!");
        }
        if (response.length() > MAX_RESPONSE_LENGTH) {
            throw new IllegalArgumentException("Текст ответа слишком длинный (до "
                    + MAX_RESPONSE_LENGTH + " символов).");
        }
    }

    private void usage(MessageDTO messageDTO) {
        messageExecutor.sendMessage(messageDTO.getChatId(),
                "Формат: .добавитькоманду имя текст\n"
                        + "Например: .добавитькоманду привет Привет, это моя команда!",
                messageDTO.getMessageId());
    }

    /** Только команды, созданные этим пользователем: они персональные. */
    public List<CustomCommand> findAll(String chatId, String userId) {
        if (Objects.isNull(chatId) || chatId.isBlank()
                || Objects.isNull(userId) || userId.isBlank()) {
            return List.of();
        }
        return commandRepo.findByChatIdAndCreatedByOrderByCommandNameAsc(chatId, userId);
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

    private int firstWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private String firstToken(String text) {
        int space = firstWhitespace(text);
        String token = space < 0 ? text : text.substring(0, space);
        return token.trim().toLowerCase(Locale.ROOT);
    }
}
