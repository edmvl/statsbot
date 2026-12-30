package ru.zhendozzz.tgbot.messageStatBot.service;

import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import ru.zhendozzz.tgbot.messageStatBot.entity.Challenge;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChallengeReg;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChallengeRegRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChallengeRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

@Service
public class ChallengeService {

    private static final String CALLBACK_PREFIX = "challenge_reg:";
    private static final DateTimeFormatter END_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final ChallengeRepo challengeRepo;
    private final ChallengeRegRepo challengeRegRepo;
    private final LogRepo logRepo;
    private final MessageExecutor messageExecutor;

    public ChallengeService(ChallengeRepo challengeRepo, ChallengeRegRepo challengeRegRepo, LogRepo logRepo, MessageExecutor messageExecutor) {
        this.challengeRepo = challengeRepo;
        this.challengeRegRepo = challengeRegRepo;
        this.logRepo = logRepo;
        this.messageExecutor = messageExecutor;
    }

    public void start(
            Integer messageId, String chatId, String chatName, LocalDateTime dateTimeStart, LocalDateTime dateTimeEnd, String description
    ) {
        Challenge existed = challengeRepo.findByChatIdAndDateTimeEndAfterAndFinished(chatId, LocalDateTime.now(), false);
        if (Objects.nonNull(existed)) {
            messageExecutor.sendMessage(chatId, "Новое событие можно запустить только после завершения текущих", messageId);
            return;
        }

        Challenge challenge = new Challenge();
        challenge.setChatId(chatId);
        challenge.setChatName(chatName);
        challenge.setDateTimeStart(dateTimeStart);
        challenge.setDateTimeEnd(dateTimeEnd);
        challenge.setDescription(description);
        challenge.setFinished(false);
        Challenge saved = challengeRepo.save(challenge);

        SendMessage sendMessage = new SendMessage();
        sendMessage.setChatId(chatId);
        StringBuilder text = new StringBuilder(Objects.toString(description, "Розыгрыш")).append(" запущен.\n");
        if (Objects.nonNull(dateTimeEnd)) {
            text.append("До ").append(dateTimeEnd.format(END_FORMAT)).append(".\n");
        }
        text.append("Нажмите кнопку «Участвовать», чтобы зарегистрироваться.");
        sendMessage.setText(text.toString());
        sendMessage.setReplyMarkup(participationKeyboard(saved.getId(), 0));
        Integer announcementMessageId = messageExecutor.sendMessage(sendMessage);
        if (Objects.nonNull(announcementMessageId)) {
            saved.setMessageId(announcementMessageId);
            challengeRepo.save(saved);
        }
        if (Objects.nonNull(messageId)) {
            messageExecutor.deleteMessage(Long.valueOf(chatId), messageId);
        }
    }

    /** Нажатие кнопки «Участвовать»: регистрируем и показываем всплывающий ответ. */
    public void handleCallback(CallbackQuery query) {
        if (Objects.isNull(query)) {
            return;
        }
        String data = query.getData();
        if (Objects.isNull(data) || !data.startsWith(CALLBACK_PREFIX)) {
            messageExecutor.answerCallbackQuery(query.getId(), "Кнопка устарела", true);
            return;
        }
        Long challengeId;
        try {
            challengeId = Long.valueOf(data.substring(CALLBACK_PREFIX.length()));
        } catch (NumberFormatException e) {
            messageExecutor.answerCallbackQuery(query.getId(), "Кнопка устарела", true);
            return;
        }
        Challenge challenge = challengeRepo.findById(challengeId).orElse(null);
        if (Objects.isNull(challenge)
                || Boolean.TRUE.equals(challenge.getFinished())
                || (Objects.nonNull(challenge.getDateTimeEnd())
                    && !challenge.getDateTimeEnd().isAfter(LocalDateTime.now()))) {
            messageExecutor.answerCallbackQuery(query.getId(), "Розыгрыш уже завершён", true);
            return;
        }
        User from = query.getFrom();
        if (Objects.isNull(from) || Objects.isNull(from.getId())) {
            messageExecutor.answerCallbackQuery(query.getId(), "Не удалось определить пользователя", true);
            return;
        }
        boolean added = register(challengeId, from.getId(), userName(from));
        messageExecutor.answerCallbackQuery(query.getId(),
                added ? "Вы зарегистрированы" : "Вы уже зарегистрированы", true);
        if (added) {
            long count = challengeRegRepo.countByChallengeId(challengeId);
            updateParticipationKeyboard(challenge, count);
        }
    }

    private boolean register(Long challengeId, Long userId, String userName) {
        ChallengeReg existed = challengeRegRepo.findByChallengeIdAndAndUserId(challengeId, userId.toString());
        if (Objects.nonNull(existed)) {
            return false;
        }
        ChallengeReg challengeReg = new ChallengeReg();
        challengeReg.setChallengeId(challengeId);
        challengeReg.setUserId(userId.toString());
        challengeReg.setUserName(userName);
        challengeRegRepo.save(challengeReg);
        return true;
    }

    private InlineKeyboardMarkup participationKeyboard(Long challengeId, long count) {
        InlineKeyboardButton button = new InlineKeyboardButton();
        button.setText("Участвовать (" + count + ")");
        button.setCallbackData(CALLBACK_PREFIX + challengeId);
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        markup.setKeyboard(List.of(List.of(button)));
        return markup;
    }

    /** Обновляет надпись на кнопке анонса после новой регистрации. */
    private void updateParticipationKeyboard(Challenge challenge, long count) {
        if (Objects.isNull(challenge.getChatId()) || Objects.isNull(challenge.getMessageId())) {
            return;
        }
        messageExecutor.editMessageReplyMarkup(challenge.getChatId(), challenge.getMessageId(),
                participationKeyboard(challenge.getId(), count));
    }

    private String userName(User user) {
        String first = Objects.toString(user.getFirstName(), "").trim();
        String last = Objects.toString(user.getLastName(), "").trim();
        if (!first.isEmpty() || !last.isEmpty()) {
            return (first + " " + last).trim();
        }
        return Objects.toString(user.getUserName(), "").trim();
    }

    public Challenge findLatest(String chatId) {
        return Objects.isNull(chatId) ? null : challengeRepo.findFirstByChatIdOrderByIdDesc(chatId);
    }

    public List<ChallengeReg> findRegistrations(Long challengeId) {
        if (Objects.isNull(challengeId)) {
            return List.of();
        }
        List<ChallengeReg> regs = challengeRegRepo.findByChallengeIdOrderByIdDesc(challengeId);
        return Objects.isNull(regs) ? List.of() : regs;
    }

    public void finish(String chatId) {
        Challenge nearest = challengeRepo.findByChatIdAndDateTimeEndLessThanAndFinished(chatId, LocalDateTime.now(), false);
        if (Objects.isNull(nearest)) {
            return;
        }
        deleteAnnouncement(nearest);
        messageExecutor.sendMessage(chatId, "Закончился " + nearest.getDescription());
        nearest.setFinished(true);
        challengeRepo.save(nearest);
        List<ChallengeReg> regs = challengeRegRepo.findByChallengeId(nearest.getId());
        if (Objects.isNull(regs) || regs.isEmpty()) {
            return;
        }
        int random = (int) (Math.random() * regs.size());
        ChallengeReg challengeReg = regs.get(random);
        String userNames = String.join(",", logRepo.findUserNameByUserId(challengeReg.getUserId()));
        User user = new User(Long.valueOf(challengeReg.getUserId()), userNames, false);
        String firstName = user.getFirstName();
        String lastName = user.getLastName();
        SendMessage sendMessage = new SendMessage();
        String text = "Победитель: ";
        sendMessage.setChatId(chatId);
        MessageEntity messageEntity = new MessageEntity();
        messageEntity.setUser(user);
        messageEntity.setOffset(text.length());
        String userIdentityText = firstName + " " + (Objects.nonNull(lastName) ? lastName : "") + "\n";
        text += userIdentityText;
        messageEntity.setLength(userIdentityText.length());
        messageEntity.setType("text_mention");
        sendMessage.setEntities(List.of(messageEntity));
        sendMessage.setText(text);
        messageExecutor.sendMessage(sendMessage);
    }

    private void deleteAnnouncement(Challenge challenge) {
        if (Objects.isNull(challenge.getMessageId()) || Objects.isNull(challenge.getChatId())) {
            return;
        }
        try {
            messageExecutor.deleteMessage(Long.valueOf(challenge.getChatId()), challenge.getMessageId());
        } catch (NumberFormatException ignored) {
            // некорректный chatId в старой записи — удалять нечего
        }
    }

    public void finishAll() {
        // Только чаты с незавершёнными челленджами: findAll() раз в минуту тянул всю таблицу,
        // которая растёт вместе с историей челленджей.
        challengeRepo.findDistinctChatIdsByFinishedFalse().forEach(this::finish);
    }
}
