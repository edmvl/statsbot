package ru.zhendozzz.tgbot.messageStatBot.service.stt;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.Voice;
import ru.zhendozzz.tgbot.messageStatBot.config.SttProperties;
import ru.zhendozzz.tgbot.messageStatBot.dto.FileDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.service.LogService;
import ru.zhendozzz.tgbot.messageStatBot.service.NeedProcessMessage;
import ru.zhendozzz.tgbot.messageStatBot.service.SettingsService;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.FileTypes;

import javax.annotation.PreDestroy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Распознаёт голосовые через локальный faster-whisper на srv1. */
@Service
@Order(100)
@Slf4j
public class VoiceTranscriptionService implements NeedProcessMessage {

    private static final int MAX_TRANSCRIPT = 3500;

    private final SttProperties properties;
    private final VoiceFileDownloader downloader;
    private final SttClient sttClient;
    private final MessageExecutor messageExecutor;
    private final SettingsService settingsService;
    private final LogService logService;
    private final ThreadPoolExecutor executor;

    public VoiceTranscriptionService(
            SttProperties properties,
            VoiceFileDownloader downloader,
            SttClient sttClient,
            MessageExecutor messageExecutor,
            SettingsService settingsService,
            LogService logService
    ) {
        this.properties = properties;
        this.downloader = downloader;
        this.sttClient = sttClient;
        this.messageExecutor = messageExecutor;
        this.settingsService = settingsService;
        this.logService = logService;

        AtomicInteger counter = new AtomicInteger();
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "voice-stt-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        this.executor = new ThreadPoolExecutor(
                2, 2, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(50),
                factory,
                (runnable, pool) -> log.warn("voice-stt: очередь переполнена, голосовое пропущено")
        );
    }

    @Override
    public void processMessage(MessageDTO messageDTO, Update update) {
        if (!properties.isEnabled() || Objects.isNull(properties.getToken()) || properties.getToken().isBlank()) {
            return;
        }
        FileDto file = messageDTO.getFile();
        if (Objects.isNull(file) || file.getFileType() != FileTypes.VOICE) {
            return;
        }
        Message message = update.getMessage();
        if (Objects.isNull(message) || Objects.isNull(message.getVoice())) {
            return;
        }
        if (Objects.nonNull(message.getFrom()) && Boolean.TRUE.equals(message.getFrom().getIsBot())) {
            return;
        }
        if (!settingsService.isEnabled(messageDTO.getChatId(), ChatSettingConstants.ENABLE_VOICE)) {
            return;
        }
        Voice voice = message.getVoice();
        if (voice.getDuration() != null && voice.getDuration() > properties.getMaxDurationSeconds()) {
            messageExecutor.sendMessage(
                    messageDTO.getChatId(),
                    "🎙 Голосовое слишком длинное, максимум " + properties.getMaxDurationSeconds() + " сек.",
                    messageDTO.getMessageId()
            );
            return;
        }

        Long chatId = messageDTO.getChatId();
        Integer messageId = messageDTO.getMessageId();
        String fileId = file.getFileId();
        executor.execute(() -> transcribe(chatId, messageId, fileId));
    }

    private void transcribe(Long chatId, Integer messageId, String fileId) {
        Path audio = null;
        try {
            audio = downloader.download(fileId);
            String text = sttClient.transcribe(audio).trim();
            if (text.isEmpty()) {
                messageExecutor.sendMessage(chatId, "🎙 Не удалось распознать речь", messageId);
                return;
            }
            if (text.length() > MAX_TRANSCRIPT) {
                text = text.substring(0, MAX_TRANSCRIPT) + "…";
            }
            logService.updateVoiceText(chatId, messageId, text);
            messageExecutor.sendMessage(chatId, "🎙 " + text, messageId);
        } catch (Exception e) {
            log.warn("voice-stt: не удалось распознать голосовое: {}", e.getMessage());
            try {
                messageExecutor.sendMessage(chatId, "🎙 Не удалось распознать речь", messageId);
            } catch (Exception ignored) {
                // пользователь мог удалить сообщение или бот потерял доступ
            }
        } finally {
            if (Objects.nonNull(audio)) {
                try {
                    Files.deleteIfExists(audio);
                } catch (Exception e) {
                    log.debug("voice-stt: не удалось удалить временный файл: {}", e.getMessage());
                }
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
