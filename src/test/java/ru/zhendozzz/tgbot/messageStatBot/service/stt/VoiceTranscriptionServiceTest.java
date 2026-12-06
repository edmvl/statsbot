package ru.zhendozzz.tgbot.messageStatBot.service.stt;

import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.Voice;
import ru.zhendozzz.tgbot.messageStatBot.config.SttProperties;
import ru.zhendozzz.tgbot.messageStatBot.dto.FileDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.service.LogService;
import ru.zhendozzz.tgbot.messageStatBot.service.SettingsService;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.FileTypes;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VoiceTranscriptionServiceTest {

    @Test
    void repliesWithRecognizedText() throws Exception {
        SttProperties properties = new SttProperties();
        properties.setToken("token");
        VoiceFileDownloader downloader = mock(VoiceFileDownloader.class);
        SttClient sttClient = mock(SttClient.class);
        MessageExecutor messageExecutor = mock(MessageExecutor.class);
        SettingsService settingsService = mock(SettingsService.class);
        LogService logService = mock(LogService.class);
        when(settingsService.isEnabled(10L, ChatSettingConstants.ENABLE_VOICE)).thenReturn(true);
        VoiceTranscriptionService service = new VoiceTranscriptionService(
                properties, downloader, sttClient, messageExecutor, settingsService, logService);

        Path audio = Files.createTempFile("voice-test-", ".ogg");
        Files.write(audio, new byte[]{1, 2, 3});
        when(downloader.download("file-id")).thenReturn(audio);
        when(sttClient.transcribe(audio)).thenReturn("привет как дела");

        Voice voice = new Voice();
        voice.setDuration(3);
        Message message = new Message();
        message.setVoice(voice);
        Update update = new Update();
        update.setMessage(message);
        MessageDTO dto = MessageDTO.builder()
                .chatId(10L)
                .messageId(20)
                .file(new FileDto(FileTypes.VOICE, "file-id", null))
                .build();

        try {
            service.processMessage(dto, update);

            verify(messageExecutor, timeout(3000))
                    .sendMessage(10L, "🎙 привет как дела", 20);
            verify(logService).updateVoiceText(10L, 20, "привет как дела");
            assertThat(Files.exists(audio)).isFalse();
        } finally {
            service.shutdown();
        }
    }
}
