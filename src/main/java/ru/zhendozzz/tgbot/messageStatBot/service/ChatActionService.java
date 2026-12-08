package ru.zhendozzz.tgbot.messageStatBot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatAction;
import ru.zhendozzz.tgbot.messageStatBot.entity.TgUser;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChatActionRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.UserRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Настраиваемые действия чата.
 *
 * <p>Администратор добавляет в настройках чата действие и его форму:
 * {@code погладить} / {@code погладил}. После этого команда {@code .погладить @ник}
 * или ответ на сообщение отвечает «Иван погладил Петра».</p>
 */
@Slf4j
@Service
public class ChatActionService implements CommandExecutable {

    private static final int MAX_ACTION_LENGTH = 32;
    private static final int MAX_PAST_FORM_LENGTH = 100;
    private static final java.util.regex.Pattern ACTION_PATTERN =
            java.util.regex.Pattern.compile("[\\p{L}\\p{N}_-]{1," + MAX_ACTION_LENGTH + "}");

    /** Служебные команды нельзя перекрывать действием. */
    private static final Set<String> RESERVED = Arrays.stream(BotCommands.values())
            .map(BotCommands::getCommand)
            .map(command -> command.replaceFirst("^[./]", ""))
            .map(command -> command.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());

    private final ChatActionRepo actionRepo;
    private final UserRepo userRepo;
    private final MessageExecutor messageExecutor;

    public ChatActionService(ChatActionRepo actionRepo,
                             UserRepo userRepo,
                             MessageExecutor messageExecutor) {
        this.actionRepo = actionRepo;
        this.userRepo = userRepo;
        this.messageExecutor = messageExecutor;
    }

    // ------------------------------------------------------------------ настройки

    public List<ChatAction> findAll(String chatId) {
        if (Objects.isNull(chatId) || chatId.isBlank()) {
            return List.of();
        }
        return actionRepo.findByChatIdOrderByActionNameAsc(chatId);
    }

    /** Есть ли в чате действие с таким именем (для запрета конфликтующих кастомных команд). */
    public boolean exists(String chatId, String actionName) {
        if (Objects.isNull(chatId) || Objects.isNull(actionName)) {
            return false;
        }
        return actionRepo.findByChatIdOrderByActionNameAsc(chatId).stream()
                .anyMatch(action -> actionName.equalsIgnoreCase(action.getActionName()));
    }

    public void add(String chatId, String rawAction, String rawPastForm) {
        if (Objects.isNull(chatId) || chatId.isBlank()) {
            throw new IllegalArgumentException("Не указан чат.");
        }
        String actionName = normalizeAction(rawAction);
        String pastForm = normalizePastForm(rawPastForm);

        if (RESERVED.stream().anyMatch(actionName::startsWith)) {
            throw new IllegalArgumentException("Это название занято служебной командой бота.");
        }
        if (actionRepo.existsByChatIdAndActionNameIgnoreCase(chatId, actionName)) {
            throw new IllegalArgumentException("Такое действие уже добавлено.");
        }

        ChatAction action = new ChatAction();
        action.setChatId(chatId);
        action.setActionName(actionName);
        action.setPastForm(pastForm);
        try {
            actionRepo.save(action);
        } catch (DataIntegrityViolationException e) {
            throw new IllegalArgumentException("Такое действие уже добавлено.");
        }
    }

    public void delete(String chatId, Long actionId) {
        if (Objects.isNull(chatId) || Objects.isNull(actionId)) {
            return;
        }
        actionRepo.findByIdAndChatId(actionId, chatId).ifPresent(actionRepo::delete);
    }

    private String normalizeAction(String rawAction) {
        String value = Objects.toString(rawAction, "").trim();
        while (value.startsWith(".") || value.startsWith("/")) {
            value = value.substring(1).trim();
        }
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Укажите действие, например: погладить.");
        }
        value = value.toLowerCase(Locale.ROOT);
        if (!ACTION_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "Действие — до " + MAX_ACTION_LENGTH + " букв, цифр, «_» или «-», без пробелов.");
        }
        return value;
    }

    private String normalizePastForm(String rawPastForm) {
        String value = Objects.toString(rawPastForm, "").trim().replaceAll("\\s+", " ");
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Укажите форму действия, например: погладил.");
        }
        if (value.length() > MAX_PAST_FORM_LENGTH) {
            throw new IllegalArgumentException("Форма действия слишком длинная (до "
                    + MAX_PAST_FORM_LENGTH + " символов).");
        }
        return value;
    }

    // -------------------------------------------------------------------- команда

    @Override
    public void executeCommand(MessageDTO messageDTO, Update update) {
        if (Objects.isNull(messageDTO) || Objects.isNull(messageDTO.getChatId())
                || Objects.isNull(messageDTO.getUserText())) {
            return;
        }
        try {
            ChatAction action = findMatching(String.valueOf(messageDTO.getChatId()), messageDTO.getUserText());
            if (Objects.isNull(action)) {
                return;
            }
            Message command = Objects.nonNull(update) ? update.getMessage() : null;
            Target target = resolveTarget(messageDTO.getUserText(), command);
            if (Objects.isNull(target)) {
                messageExecutor.sendMessage(messageDTO.getChatId(),
                        "Кого " + action.getActionName()
                                + "? Ответьте на сообщение или укажите @ник.",
                        messageDTO.getMessageId());
                return;
            }
            String text = authorName(messageDTO, command) + " "
                    + action.getPastForm() + " " + target.name();
            Integer replyTo = Objects.nonNull(target.replyMessageId())
                    ? target.replyMessageId()
                    : messageDTO.getMessageId();
            messageExecutor.sendMessage(messageDTO.getChatId(), text, replyTo);
        } catch (Exception e) {
            log.error("Не удалось выполнить действие в чате {}: {}",
                    messageDTO.getChatId(), e.getMessage());
        }
    }

    private ChatAction findMatching(String chatId, String text) {
        String value = text.trim();
        if (!value.startsWith(".")) {
            return null;
        }
        return actionRepo.findByChatIdOrderByActionNameAsc(chatId).stream()
                .filter(action -> matches(value, action.getActionName()))
                .max(Comparator.comparingInt(action -> action.getActionName().length()))
                .orElse(null);
    }

    private boolean matches(String text, String actionName) {
        if (Objects.isNull(actionName) || actionName.isBlank()) {
            return false;
        }
        String prefix = "." + actionName;
        if (!text.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return false;
        }
        if (text.length() == prefix.length()) {
            return true;
        }
        char next = text.charAt(prefix.length());
        return !Character.isLetterOrDigit(next) && next != '_' && next != '-';
    }

    // ---------------------------------------------------------------- получатель

    private Target resolveTarget(String userText, Message command) {
        if (Objects.isNull(command)) {
            return targetFromText(userText);
        }
        Message reply = command.getReplyToMessage();
        if (Objects.nonNull(reply)) {
            Target fromReply = targetFromReply(reply);
            if (Objects.nonNull(fromReply)) {
                return fromReply;
            }
        }
        Target fromEntity = targetFromEntities(command);
        if (Objects.nonNull(fromEntity)) {
            return fromEntity;
        }
        return targetFromText(userText);
    }

    /** Ответ на сообщение: автор этого сообщения (или канал, если писал от его имени). */
    private Target targetFromReply(Message reply) {
        Chat senderChat = reply.getSenderChat();
        if (Objects.nonNull(senderChat) && Objects.nonNull(senderChat.getTitle())
                && !senderChat.getTitle().isBlank()) {
            return new Target(senderChat.getTitle(), reply.getMessageId());
        }
        User from = reply.getFrom();
        if (Objects.isNull(from)) {
            return null;
        }
        String name = displayName(from);
        return Objects.isNull(name) ? null : new Target(name, reply.getMessageId());
    }

    /** Упоминание через @: Telegram отдаёт либо готового user, либо только username. */
    private Target targetFromEntities(Message command) {
        List<MessageEntity> entities = command.getEntities();
        String text = command.getText();
        if (Objects.isNull(entities) || Objects.isNull(text)) {
            return null;
        }
        for (MessageEntity entity : entities) {
            if (Objects.isNull(entity) || Objects.isNull(entity.getType())) {
                continue;
            }
            if ("text_mention".equals(entity.getType()) && Objects.nonNull(entity.getUser())) {
                String name = displayName(entity.getUser());
                if (Objects.nonNull(name)) {
                    return new Target(name, null);
                }
            }
            if ("mention".equals(entity.getType())) {
                String mention = entityText(text, entity);
                if (Objects.nonNull(mention)) {
                    return new Target(displayNameByUsername(mention.replace("@", "").trim()), null);
                }
            }
        }
        return null;
    }

    /** Запасной разбор @ника из текста, если Telegram не прислал entities. */
    private Target targetFromText(String userText) {
        if (Objects.isNull(userText)) {
            return null;
        }
        int at = userText.indexOf('@');
        if (at < 0 || at == userText.length() - 1) {
            return null;
        }
        String tail = userText.substring(at + 1);
        int end = 0;
        while (end < tail.length()) {
            char c = tail.charAt(end);
            if (!Character.isLetterOrDigit(c) && c != '_') {
                break;
            }
            end++;
        }
        if (end < 3) {
            return null;
        }
        return new Target(displayNameByUsername(tail.substring(0, end)), null);
    }

    private String entityText(String text, MessageEntity entity) {
        int start = Objects.isNull(entity.getOffset()) ? 0 : entity.getOffset();
        int length = Objects.isNull(entity.getLength()) ? 0 : entity.getLength();
        int end = start + length;
        if (start < 0 || end > text.length()) {
            return null;
        }
        return text.substring(start, end);
    }

    // -------------------------------------------------------------------- имена

    private String authorName(MessageDTO messageDTO, Message command) {
        if (Objects.nonNull(command)) {
            Chat senderChat = command.getSenderChat();
            if (Objects.nonNull(senderChat) && Objects.nonNull(senderChat.getTitle())
                    && !senderChat.getTitle().isBlank()) {
                return senderChat.getTitle();
            }
        }
        String name = joinNames(messageDTO.getUserFirstName(), messageDTO.getUserLastName());
        if (!name.isEmpty()) {
            return name;
        }
        String userName = messageDTO.getUserName();
        return Objects.nonNull(userName) && !userName.isBlank() ? "@" + userName : "Кто-то";
    }

    private String displayName(User user) {
        if (Objects.isNull(user)) {
            return null;
        }
        if (Objects.nonNull(user.getId())) {
            Optional<TgUser> saved = userRepo.findById(String.valueOf(user.getId()));
            if (saved.isPresent()) {
                String name = displayName(saved.get());
                if (Objects.nonNull(name)) {
                    return name;
                }
            }
        }
        String name = joinNames(user.getFirstName(), user.getLastName());
        if (!name.isEmpty()) {
            return name;
        }
        String userName = user.getUserName();
        if (Objects.nonNull(userName) && !userName.isBlank()) {
            return "@" + userName;
        }
        return Objects.nonNull(user.getId()) ? String.valueOf(user.getId()) : "пользователь";
    }

    private String displayName(TgUser user) {
        if (Objects.isNull(user)) {
            return null;
        }
        String name = joinNames(user.getFirstName(), user.getLastName());
        if (!name.isEmpty()) {
            return name;
        }
        if (Objects.nonNull(user.getUserName()) && !user.getUserName().isBlank()) {
            return "@" + user.getUserName();
        }
        return Objects.nonNull(user.getId()) ? user.getId() : null;
    }

    private String displayNameByUsername(String username) {
        if (Objects.isNull(username) || username.isBlank()) {
            return "@ник";
        }
        return userRepo.findFirstByUserNameIgnoreCase(username)
                .map(this::displayName)
                .filter(Objects::nonNull)
                .orElse("@" + username);
    }

    private String joinNames(String firstName, String lastName) {
        return (Objects.toString(firstName, "").trim() + " "
                + Objects.toString(lastName, "").trim()).trim();
    }

    private record Target(String name, Integer replyMessageId) {
    }
}
