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
import ru.zhendozzz.tgbot.messageStatBot.entity.Marriage;
import ru.zhendozzz.tgbot.messageStatBot.entity.TgUser;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.MarriageRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.UserRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.AccessConstants;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Браки в чате: {@code .брак @ник1 @ник2} (только админ) и {@code .развод}
 * (супруг или админ). Свидетельство рисуется в A4 и отправляется картинкой.
 */
@Slf4j
@Service
public class MarriageService implements CommandExecutable {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.forLanguageTag("ru"));
    private static final Pattern RAW_MENTION = Pattern.compile("@([A-Za-z0-9_]{3,})");

    private final MarriageRepo marriageRepo;
    private final UserRepo userRepo;
    private final MessageExecutor messageExecutor;
    private final SettingsService settingsService;
    private final MarriageCertificateService certificateService;

    public MarriageService(MarriageRepo marriageRepo,
                           UserRepo userRepo,
                           MessageExecutor messageExecutor,
                           SettingsService settingsService,
                           MarriageCertificateService certificateService) {
        this.marriageRepo = marriageRepo;
        this.userRepo = userRepo;
        this.messageExecutor = messageExecutor;
        this.settingsService = settingsService;
        this.certificateService = certificateService;
    }

    @Override
    public void executeCommand(MessageDTO messageDTO, Update update) {
        if (Objects.isNull(messageDTO) || Objects.isNull(messageDTO.getChatId())
                || Objects.isNull(messageDTO.getUserText())) {
            return;
        }
        String text = messageDTO.getUserText().trim().toLowerCase(Locale.ROOT);
        if (startsWithCommand(text, BotCommands.MARRIAGE.getCommand())) {
            handleMarriage(messageDTO, update);
        } else if (startsWithCommand(text, BotCommands.DIVORCE.getCommand())) {
            handleDivorce(messageDTO, update);
        }
    }

    // ------------------------------------------------------------------- брак

    private void handleMarriage(MessageDTO messageDTO, Update update) {
        Long chatId = messageDTO.getChatId();
        if (!isAdmin(chatId, messageDTO.getUserId())) {
            reply(messageDTO, "Женить может только администратор чата.");
            return;
        }
        List<MarriageUser> users = resolveMentions(messageDTO, update);
        if (users.size() != 2) {
            reply(messageDTO, "Укажите ровно два @ника: .брак @ник1 @ник2");
            return;
        }
        MarriageUser first = users.get(0);
        MarriageUser second = users.get(1);
        if (first.id().equals(second.id())) {
            reply(messageDTO, "Нельзя женить одного и того же участника.");
            return;
        }

        List<Marriage> firstActive = marriageRepo.findActiveByUser(String.valueOf(chatId), first.id());
        if (!firstActive.isEmpty()) {
            reply(messageDTO, first.name() + " уже в браке с " + partnerName(firstActive.get(0), first.id()) + ".");
            return;
        }
        List<Marriage> secondActive = marriageRepo.findActiveByUser(String.valueOf(chatId), second.id());
        if (!secondActive.isEmpty()) {
            reply(messageDTO, second.name() + " уже в браке с " + partnerName(secondActive.get(0), second.id()) + ".");
            return;
        }

        Marriage marriage = new Marriage();
        marriage.setChatId(String.valueOf(chatId));
        marriage.setUser1Id(first.id());
        marriage.setUser2Id(second.id());
        marriage.setUser1Name(first.name());
        marriage.setUser2Name(second.name());
        marriage.setUser1Username(first.username());
        marriage.setUser2Username(second.username());
        marriage.setMarriedAt(LocalDateTime.now());
        marriage.setCreatedBy(Objects.toString(messageDTO.getUserId(), null));
        try {
            marriageRepo.save(marriage);
        } catch (DataIntegrityViolationException e) {
            reply(messageDTO, "Не удалось заключить брак: попробуйте ещё раз.");
            return;
        }
        sendCertificate(messageDTO, marriage);
    }

    private void sendCertificate(MessageDTO messageDTO, Marriage marriage) {
        String couple = coupleNames(marriage);
        String date = DATE.format(marriage.getMarriedAt());
        String caption = "Свидетельство о браке: " + couple + " · " + date;
        Path file = null;
        try {
            byte[] png = certificateService.render(marriage, chatName(messageDTO));
            file = Files.createTempFile("marriage-", ".png");
            Files.write(file, png);
            String sent = messageExecutor.sendMediaFiles(
                    String.valueOf(messageDTO.getChatId()), caption, List.of(file.toFile()));
            if (Objects.isNull(sent)) {
                messageExecutor.sendMessage(messageDTO.getChatId(),
                        "Брак заключён: " + couple + " · " + date + ".",
                        messageDTO.getMessageId());
            }
        } catch (Exception e) {
            log.error("Не удалось отправить свидетельство о браке: {}", e.getMessage());
            messageExecutor.sendMessage(messageDTO.getChatId(),
                    "Брак заключён: " + couple + " · " + date + ".",
                    messageDTO.getMessageId());
        } finally {
            if (Objects.nonNull(file)) {
                try {
                    Files.deleteIfExists(file);
                } catch (Exception ignored) {
                    // временный файл не критичен
                }
            }
        }
    }

    // ----------------------------------------------------------------- развод

    private void handleDivorce(MessageDTO messageDTO, Update update) {
        Long chatId = messageDTO.getChatId();
        Long userId = messageDTO.getUserId();
        String chatKey = String.valueOf(chatId);
        boolean admin = isAdmin(chatId, userId);

        // Админ с двумя упоминаниями разводит именно указанную пару, даже если
        // сам состоит в браке в этом чате.
        if (admin) {
            List<MarriageUser> pair = resolveMentions(messageDTO, update);
            if (pair.size() == 2) {
                Optional<Marriage> active = marriageRepo.findActivePair(
                        chatKey, pair.get(0).id(), pair.get(1).id());
                if (active.isEmpty()) {
                    reply(messageDTO, "Активный брак между этими участниками не найден.");
                } else {
                    close(active.get(), messageDTO);
                }
                return;
            }
        }

        List<Marriage> own = Objects.isNull(userId)
                ? List.of()
                : marriageRepo.findActiveByUser(chatKey, String.valueOf(userId));
        if (!own.isEmpty()) {
            close(own.get(0), messageDTO);
            return;
        }
        if (!admin) {
            reply(messageDTO, "Развести может только администратор чата или один из супругов.");
            return;
        }

        List<MarriageUser> users = resolveMentions(messageDTO, update);
        if (users.isEmpty()) {
            reply(messageDTO, "Укажите пару: .развод @ник1 @ник2");
            return;
        }
        if (users.size() == 1) {
            List<Marriage> active = marriageRepo.findActiveByUser(chatKey, users.get(0).id());
            if (active.isEmpty()) {
                reply(messageDTO, "Активный брак не найден.");
            } else {
                close(active.get(0), messageDTO);
            }
            return;
        }
        reply(messageDTO, "Укажите не больше двух @ников.");
    }

    private void close(Marriage marriage, MessageDTO messageDTO) {
        marriage.setDivorcedAt(LocalDateTime.now());
        marriageRepo.save(marriage);
        reply(messageDTO, "Брак расторгнут: " + coupleNames(marriage)
                + ". Длительность: " + durationText(marriage) + ".");
    }

    // -------------------------------------------------------------- статистика

    public List<Marriage> topLongest(String chatId) {
        if (Objects.isNull(chatId) || chatId.isBlank()) {
            return List.of();
        }
        return marriageRepo.findTop3ByChatIdAndDivorcedAtIsNullOrderByMarriedAtAsc(chatId);
    }

    public String coupleNames(Marriage marriage) {
        return spouseName(marriage.getUser1Name(), marriage.getUser1Username(), marriage.getUser1Id())
                + " и "
                + spouseName(marriage.getUser2Name(), marriage.getUser2Username(), marriage.getUser2Id());
    }

    public String durationText(Marriage marriage) {
        long days = days(marriage);
        return days + " " + daysWord(days);
    }

    public long days(Marriage marriage) {
        if (Objects.isNull(marriage.getMarriedAt())) {
            return 0;
        }
        return Math.max(0, ChronoUnit.DAYS.between(marriage.getMarriedAt().toLocalDate(), LocalDate.now()));
    }

    // ------------------------------------------------------------------ утилиты

    private boolean isAdmin(Long chatId, Long userId) {
        if (Objects.isNull(chatId) || Objects.isNull(userId)) {
            return false;
        }
        return AccessConstants.SUPER_ADMIN_ID.equals(userId)
                || settingsService.isUserAdmin(chatId, userId);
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

    private void reply(MessageDTO messageDTO, String text) {
        messageExecutor.sendMessage(messageDTO.getChatId(), text, messageDTO.getMessageId());
    }

    private String partnerName(Marriage marriage, String userId) {
        if (marriage.getUser1Id().equals(userId)) {
            return spouseName(marriage.getUser2Name(), marriage.getUser2Username(), marriage.getUser2Id());
        }
        return spouseName(marriage.getUser1Name(), marriage.getUser1Username(), marriage.getUser1Id());
    }

    private String spouseName(String name, String username, String id) {
        String value = Objects.toString(name, "").trim();
        if (!value.isEmpty()) {
            return value;
        }
        if (Objects.nonNull(username) && !username.isBlank()) {
            return "@" + username;
        }
        return Objects.toString(id, "участник");
    }

    private String chatName(MessageDTO messageDTO) {
        return Objects.toString(messageDTO.getChatName(), "").trim();
    }

    private String daysWord(long days) {
        long lastTwo = days % 100;
        long last = days % 10;
        if (last == 1 && lastTwo != 11) {
            return "день";
        }
        if (last >= 2 && last <= 4 && (lastTwo < 12 || lastTwo > 14)) {
            return "дня";
        }
        return "дней";
    }

    // ---------------------------------------------------------------- упоминания

    private List<MarriageUser> resolveMentions(MessageDTO messageDTO, Update update) {
        List<MarriageUser> result = new ArrayList<>();
        Message command = Objects.nonNull(update) ? update.getMessage() : null;
        if (Objects.nonNull(command)) {
            for (MessageEntity entity : safe(command.getEntities())) {
                if (Objects.isNull(entity) || Objects.isNull(entity.getType())) {
                    continue;
                }
                if ("text_mention".equals(entity.getType()) && Objects.nonNull(entity.getUser())) {
                    add(result, fromUser(entity.getUser()));
                } else if ("mention".equals(entity.getType())) {
                    String mention = entityText(command.getText(), entity);
                    if (Objects.nonNull(mention)) {
                        add(result, fromUsername(mention.replace("@", "").trim()));
                    }
                }
            }
        }
        if (result.size() < 2) {
            Matcher matcher = RAW_MENTION.matcher(Objects.toString(messageDTO.getUserText(), ""));
            while (matcher.find()) {
                add(result, fromUsername(matcher.group(1)));
            }
        }
        return result;
    }

    private void add(List<MarriageUser> users, MarriageUser candidate) {
        if (Objects.isNull(candidate)) {
            return;
        }
        boolean exists = users.stream().anyMatch(user -> user.id().equals(candidate.id()));
        if (!exists) {
            users.add(candidate);
        }
    }

    private MarriageUser fromUser(User user) {
        if (Objects.isNull(user) || Objects.isNull(user.getId()) || Boolean.TRUE.equals(user.getIsBot())) {
            return null;
        }
        Optional<TgUser> saved = userRepo.findById(String.valueOf(user.getId()));
        if (saved.isPresent()) {
            return fromTgUser(saved.get());
        }
        String name = joinNames(user.getFirstName(), user.getLastName());
        String username = trimToNull(user.getUserName());
        return new MarriageUser(String.valueOf(user.getId()), fallbackName(name, username, user.getId()), username);
    }

    private MarriageUser fromTgUser(TgUser user) {
        if (Objects.isNull(user) || Objects.isNull(user.getId())) {
            return null;
        }
        String name = joinNames(user.getFirstName(), user.getLastName());
        String username = trimToNull(user.getUserName());
        return new MarriageUser(user.getId(), fallbackName(name, username, user.getId()), username);
    }

    private MarriageUser fromUsername(String username) {
        String value = trimToNull(username);
        if (Objects.isNull(value)) {
            return null;
        }
        Optional<TgUser> saved = userRepo.findFirstByUserNameIgnoreCase(value);
        if (saved.isPresent()) {
            return fromTgUser(saved.get());
        }
        Chat chat = messageExecutor.getChat("@" + value);
        if (Objects.isNull(chat) || Objects.isNull(chat.getId()) || !"private".equals(chat.getType())) {
            return null;
        }
        String name = joinNames(chat.getFirstName(), chat.getLastName());
        String chatUsername = trimToNull(chat.getUserName());
        return new MarriageUser(String.valueOf(chat.getId()),
                fallbackName(name, chatUsername, chat.getId()), chatUsername);
    }

    private String entityText(String text, MessageEntity entity) {
        if (Objects.isNull(text) || Objects.isNull(entity.getOffset()) || Objects.isNull(entity.getLength())) {
            return null;
        }
        int start = entity.getOffset();
        int end = start + entity.getLength();
        if (start < 0 || end > text.length()) {
            return null;
        }
        return text.substring(start, end);
    }

    private String fallbackName(String name, String username, Object id) {
        if (Objects.nonNull(name) && !name.isBlank()) {
            return name;
        }
        if (Objects.nonNull(username) && !username.isBlank()) {
            return "@" + username;
        }
        return String.valueOf(id);
    }

    private String joinNames(String firstName, String lastName) {
        return (Objects.toString(firstName, "").trim() + " "
                + Objects.toString(lastName, "").trim()).trim();
    }

    private String trimToNull(String value) {
        return Objects.isNull(value) || value.isBlank() ? null : value.trim();
    }

    private <T> List<T> safe(List<T> list) {
        return Objects.isNull(list) ? List.of() : list;
    }

    private record MarriageUser(String id, String name, String username) {
    }
}
