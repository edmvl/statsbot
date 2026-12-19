package ru.zhendozzz.tgbot.messageStatBot.service;

import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatMessageDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatViewDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.FileDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.dto.TripMessageInfo;
import ru.zhendozzz.tgbot.messageStatBot.entity.Log;
import ru.zhendozzz.tgbot.messageStatBot.entity.LogEdit;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogEditRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import org.springframework.data.domain.PageRequest;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.logging.Level;

@Service
@Order(0)
@lombok.extern.java.Log
public class LogService implements NeedProcessMessage {

    /** Отдельный slf4j-логер: сообщения бота видны в общем логе приложения. */
    private static final org.slf4j.Logger BOT_LOG = org.slf4j.LoggerFactory.getLogger(LogService.class);

    /** Тип записи для сообщений самого бота: видны в истории, но не идут в статистику. */
    public static final String LOGGER_BOT = "bot";

    /** Как часто перечитывать id канала поездок (чтобы не ходить в БД на каждое сообщение). */
    private static final long TRIP_CHAT_CACHE_MS = 60_000;

    private final LogRepo logRepo;
    private final LogEditRepo logEditRepo;
    private final SettingsService settingsService;
    private final TripMessageParser tripMessageParser;
    private final TripDuplicateService tripDuplicateService;

    private volatile boolean tripChatLoaded;
    private volatile long tripChatLoadedAt;
    private volatile String cachedTripChatId;

    public LogService(LogRepo logRepo, LogEditRepo logEditRepo,
                      SettingsService settingsService, TripMessageParser tripMessageParser,
                      TripDuplicateService tripDuplicateService) {
        this.logRepo = logRepo;
        this.logEditRepo = logEditRepo;
        this.settingsService = settingsService;
        this.tripMessageParser = tripMessageParser;
        this.tripDuplicateService = tripDuplicateService;
    }

    public List<ChatMessageDto> findByChatId(String chatId, int page, int size) {
        return logRepo.getMessagesByChatId(chatId, PageRequest.of(page, size)).getContent();
    }

    public List<String> findTripFromPoints() {
        return logRepo.findDistinctTripFrom();
    }

    public List<String> findTripToPoints() {
        return logRepo.findDistinctTripTo();
    }

    public String findChatName(String chatId) {
        return logRepo.findChatNameByChatId(chatId);
    }

    public Log findLogById(Long id) {
        return Objects.isNull(id) ? null : logRepo.findById(id).orElse(null);
    }

    public long countNewerMessages(String chatId, LocalDateTime dateTime, Long id) {
        return logRepo.countNewerMessages(chatId, dateTime, id);
    }

    public List<ChatViewDto> getAllChats() {
        return logRepo.getAllChats();
    }

    /** Предыдущие версии сообщений страницы: id строки лога → версии по порядку. */
    public Map<Long, List<LogEdit>> findEdits(Collection<Long> logIds) {
        if (Objects.isNull(logIds) || logIds.isEmpty()) {
            return Map.of();
        }
        return logEditRepo.findByLogIdInOrderByIdAsc(logIds).stream()
                .collect(Collectors.groupingBy(LogEdit::getLogId, LinkedHashMap::new, Collectors.toList()));
    }

    public void save(MessageDTO messageDTO) {
        log.log(Level.INFO,
                String.format("%s %s %s", messageDTO.getChatName(), messageDTO.getUserName(), messageDTO.getUserText()));
        Log log = new Log();
        log.setChatId(String.valueOf(messageDTO.getChatId()));
        log.setChatName(messageDTO.getChatName());
        log.setUserId(String.valueOf(messageDTO.getUserId()));
        log.setDateTime(messageDTO.getDateTime());
        log.setMessageId(messageDTO.getMessageId());
        log.setDeleted(false);
        log.setLoggerType(messageDTO.isServiceMessage() ? "service" : "chatbot");
        applyContent(log, messageDTO);
        Log saved = logRepo.save(log);
        tripDuplicateService.regroup(saved);
    }

    /**
     * Правка сообщения: текущую версию складываем в {@code log_edit}, в {@code log}
     * оставляем новую. Так в истории видно последнюю версию, а старые доступны
     * по кнопке «История изменений».
     */
    public void updateEdited(MessageDTO messageDTO) {
        String chatId = String.valueOf(messageDTO.getChatId());
        Log existing = logRepo.findFirstByChatIdAndMessageId(chatId, messageDTO.getMessageId())
                .orElse(null);
        if (Objects.isNull(existing) && Objects.nonNull(messageDTO.getDateTime())) {
            // Сообщение сохранили до появления message_id — ищем по автору и времени отправки
            // (у правки date = время отправки исходного сообщения).
            existing = logRepo.findFirstByChatIdAndUserIdAndDateTime(
                            chatId, String.valueOf(messageDTO.getUserId()), messageDTO.getDateTime())
                    .orElse(null);
        }
        if (Objects.isNull(existing)) {
            // Старую версию взять неоткуда — сохраняем хотя бы актуальную.
            save(messageDTO);
            return;
        }
        if (Objects.isNull(existing.getMessageId())) {
            // Запоминаем id, чтобы следующая правка находилась по нему.
            existing.setMessageId(messageDTO.getMessageId());
        }
        LocalDateTime editedAt = Objects.nonNull(messageDTO.getEditDateTime())
                ? messageDTO.getEditDateTime()
                : LocalDateTime.now();

        LogEdit previous = new LogEdit();
        previous.setLogId(existing.getId());
        previous.setText(existing.getText());
        previous.setFileType(existing.getFileType());
        previous.setFile(existing.getFile());
        previous.setEditedAt(editedAt);
        logEditRepo.save(previous);

        applyContent(existing, messageDTO);
        existing.setEditedAt(editedAt);
        Log saved = logRepo.save(existing);
        tripDuplicateService.regroup(saved);
    }

    /**
     * Сохраняет сообщение, отправленное самим ботом (статистика, саммари, реклама и т.п.).
     * Такие записи нужны в истории чата, но не должны попадать в статистику:
     * у них {@code logger_type = bot} и нет автора.
     */
    public void saveBotMessage(String chatId, Integer messageId, String text) {
        if (Objects.isNull(chatId) || Objects.isNull(messageId)
                || Objects.isNull(text) || text.isBlank()) {
            BOT_LOG.warn("bot-message: пропуск записи (chat={}, messageId={}, пустой текст={})",
                    chatId, messageId, Objects.isNull(text) || text.isBlank());
            return;
        }
        try {
            Log log = new Log();
            log.setChatId(chatId);
            log.setMessageId(messageId);
            log.setDateTime(LocalDateTime.now());
            log.setLoggerType(LOGGER_BOT);
            log.setDeleted(false);
            // Сообщения бота не участвуют в распознавании поездок.
            log.setTripParsed(true);
            log.setText(text);
            Log saved = logRepo.save(log);
            BOT_LOG.info("bot-message: сохранено id={} в чате {} (messageId={})",
                    saved.getId(), chatId, messageId);
        } catch (Exception e) {
            // История бота — вспомогательная: сбой записи не должен ломать отправку.
            BOT_LOG.warn("Не удалось сохранить сообщение бота в чате {}: {}", chatId, e.toString());
        }
    }

    /** Помечает сообщение удалённым (бот удалил его сам, например по фильтру слов). */
    public void markDeleted(Long chatId, Integer messageId) {
        if (Objects.isNull(chatId) || Objects.isNull(messageId)) {
            return;
        }
        logRepo.findFirstByChatIdAndMessageId(String.valueOf(chatId), messageId)
                .ifPresent(log -> {
                    log.setDeleted(true);
                    logRepo.save(log);
                });
    }

    /** Дописывает распознанный текст голосового в уже сохранённую запись истории. */
    public void updateVoiceText(Long chatId, Integer messageId, String text) {
        if (Objects.isNull(chatId) || Objects.isNull(messageId)
                || Objects.isNull(text) || text.isBlank()) {
            return;
        }
        logRepo.findFirstByChatIdAndMessageId(String.valueOf(chatId), messageId)
                .ifPresent(log -> {
                    log.setText(text);
                    logRepo.save(log);
                });
    }

    private void applyContent(Log log, MessageDTO messageDTO) {
        log.setText(messageDTO.getUserText());
        log.setReplyToMessageId(messageDTO.getReplyMessageId());
        log.setFileType(null);
        log.setFile(null);
        log.setFileName(null);
        FileDto file = messageDTO.getFile();
        if (Objects.nonNull(file)) {
            log.setFileType(file.getFileType().getFileType());
            log.setFile(file.getFileId());
            log.setFileName(file.getFileName());
        }
        applyTripRecognition(log, messageDTO);
        log.setTripParsed(true);
    }

    /**
     * Распознаём направление и время только для сообщений канала поездок.
     * Id канала кешируется на минуту, чтобы не делать запрос к настройкам на каждое сообщение.
     */
    private void applyTripRecognition(Log log, MessageDTO messageDTO) {
        String tripChatId = tripChatId();
        if (messageDTO.isServiceMessage() || tripChatId == null
                || !tripChatId.equals(String.valueOf(messageDTO.getChatId()))) {
            log.setTripFrom(null);
            log.setTripTo(null);
            log.setTripTime(null);
            log.setTripSeekingCar(false);
            log.setTripSeats(null);
            return;
        }
        TripMessageInfo info = tripMessageParser.parse(messageDTO.getUserText(), messageDTO.getDateTime());
        log.setTripFrom(info.from());
        log.setTripTo(info.to());
        log.setTripTime(info.tripTime());
        log.setTripSeekingCar(info.seekingCar());
        log.setTripSeats(info.seats());
    }

    private String tripChatId() {
        long now = System.currentTimeMillis();
        if (!tripChatLoaded || now - tripChatLoadedAt >= TRIP_CHAT_CACHE_MS) {
            synchronized (this) {
                if (!tripChatLoaded || now - tripChatLoadedAt >= TRIP_CHAT_CACHE_MS) {
                    cachedTripChatId = settingsService.findTripChannelId();
                    tripChatLoadedAt = now;
                    tripChatLoaded = true;
                }
            }
        }
        return cachedTripChatId;
    }

    @Override
    public void processMessage(MessageDTO messageDTO, Update update) {
        if (messageDTO.isEdited()) {
            updateEdited(messageDTO);
            return;
        }
        save(messageDTO);
    }
}
