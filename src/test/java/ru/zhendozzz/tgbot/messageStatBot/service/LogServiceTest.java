package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ru.zhendozzz.tgbot.messageStatBot.dto.FileDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.Log;
import ru.zhendozzz.tgbot.messageStatBot.entity.LogEdit;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogEditRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.FileTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LogServiceTest {

    private static final LocalDateTime SENT_AT = LocalDateTime.of(2026, 10, 22, 12, 0);

    private final LogRepo logRepo = mock(LogRepo.class);
    private final LogEditRepo logEditRepo = mock(LogEditRepo.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final TripDuplicateService tripDuplicateService = mock(TripDuplicateService.class);
    private final LogService service = new LogService(
            logRepo, logEditRepo, settingsService, new TripMessageParser(), tripDuplicateService);

    @Test
    void savesNewMessageWithTelegramId() {
        service.save(dto(false));

        ArgumentCaptor<Log> captor = ArgumentCaptor.forClass(Log.class);
        verify(logRepo).save(captor.capture());
        Log saved = captor.getValue();
        assertThat(saved.getMessageId()).isEqualTo(10);
        assertThat(saved.getText()).isEqualTo("новый текст");
        assertThat(saved.getDeleted()).isFalse();
        assertThat(saved.getEditedAt()).isNull();
        assertThat(saved.getTripParsed()).isTrue();
        verify(logEditRepo, never()).save(any(LogEdit.class));
    }

    @Test
    void savesFileMetadataInSeparateFields() {
        MessageDTO dto = MessageDTO.builder()
                .chatId(-100L)
                .chatName("Чат")
                .messageId(15)
                .userId(1L)
                .dateTime(SENT_AT)
                .userText("")
                .file(new FileDto(FileTypes.DOCUMENT, "file-id", "договор.pdf"))
                .build();

        service.save(dto);

        ArgumentCaptor<Log> captor = ArgumentCaptor.forClass(Log.class);
        verify(logRepo).save(captor.capture());
        Log saved = captor.getValue();
        assertThat(saved.getFileType()).isEqualTo("document");
        assertThat(saved.getFile()).isEqualTo("file-id");
        assertThat(saved.getFileName()).isEqualTo("договор.pdf");
    }

    @Test
    void recognizesTripForTripChannel() {
        when(settingsService.findTripChannelId()).thenReturn("-100");
        MessageDTO dto = MessageDTO.builder()
                .chatId(-100L)
                .chatName("Попутчики")
                .messageId(11)
                .dateTime(SENT_AT)
                .userId(777L)
                .userName("ivan")
                .userText("Урмары-Чебоксары завтра в 18:00")
                .build();

        service.save(dto);

        ArgumentCaptor<Log> captor = ArgumentCaptor.forClass(Log.class);
        verify(logRepo).save(captor.capture());
        Log saved = captor.getValue();
        assertThat(saved.getTripFrom()).isEqualTo("Урмары");
        assertThat(saved.getTripTo()).isEqualTo("Чебоксары");
        assertThat(saved.getTripTime()).isEqualTo(LocalDateTime.of(2026, 10, 23, 18, 0));
        assertThat(saved.getTripSeekingCar()).isFalse();
    }

    @Test
    void doesNotRecognizeTripOutsideTripChannel() {
        when(settingsService.findTripChannelId()).thenReturn("-200");
        service.save(dto(false));

        ArgumentCaptor<Log> captor = ArgumentCaptor.forClass(Log.class);
        verify(logRepo).save(captor.capture());
        assertThat(captor.getValue().getTripFrom()).isNull();
        assertThat(captor.getValue().getTripTo()).isNull();
        assertThat(captor.getValue().getTripTime()).isNull();
    }

    @Test
    void editStoresPreviousVersionAndKeepsLatest() {
        Log existing = log(1L, "старый текст");
        when(logRepo.findFirstByChatIdAndMessageId("-100", 10)).thenReturn(Optional.of(existing));

        service.updateEdited(dto(true));

        ArgumentCaptor<LogEdit> captor = ArgumentCaptor.forClass(LogEdit.class);
        verify(logEditRepo).save(captor.capture());
        LogEdit previous = captor.getValue();
        assertThat(previous.getLogId()).isEqualTo(1L);
        assertThat(previous.getText()).isEqualTo("старый текст");
        assertThat(previous.getEditedAt()).isNotNull();

        // В основной таблице — последняя версия.
        assertThat(existing.getText()).isEqualTo("новый текст");
        assertThat(existing.getEditedAt()).isNotNull();
        verify(logRepo).save(existing);
    }

    @Test
    void editOfUnknownMessageIsSavedAsNew() {
        when(logRepo.findFirstByChatIdAndMessageId("-100", 10)).thenReturn(Optional.empty());

        service.updateEdited(dto(true));

        // Старой версии нет (сообщение появилось до учёта правок) — просто сохраняем.
        verify(logRepo).save(any(Log.class));
        verify(logEditRepo, never()).save(any(LogEdit.class));
    }

    @Test
    void editFindsPreDeployMessageByAuthorAndDate() {
        // Сообщение сохранили до появления message_id: находим его по автору и времени.
        Log existing = log(5L, "старый текст");
        existing.setMessageId(null);
        when(logRepo.findFirstByChatIdAndMessageId("-100", 10)).thenReturn(Optional.empty());
        when(logRepo.findFirstByChatIdAndUserIdAndDateTime("-100", "777", SENT_AT))
                .thenReturn(Optional.of(existing));

        service.updateEdited(dto(true));

        assertThat(existing.getMessageId()).isEqualTo(10);
        assertThat(existing.getText()).isEqualTo("новый текст");
        assertThat(existing.getEditedAt()).isNotNull();

        ArgumentCaptor<LogEdit> captor = ArgumentCaptor.forClass(LogEdit.class);
        verify(logEditRepo).save(captor.capture());
        assertThat(captor.getValue().getText()).isEqualTo("старый текст");
    }

    @Test
    void savesBotMessageWithBotMarker() {
        service.saveBotMessage("-100", 55, "Топ 10 болтунов за день");

        ArgumentCaptor<Log> captor = ArgumentCaptor.forClass(Log.class);
        verify(logRepo).save(captor.capture());
        Log saved = captor.getValue();
        assertThat(saved.getChatId()).isEqualTo("-100");
        assertThat(saved.getMessageId()).isEqualTo(55);
        assertThat(saved.getText()).isEqualTo("Топ 10 болтунов за день");
        assertThat(saved.getLoggerType()).isEqualTo(LogService.LOGGER_BOT);
        assertThat(saved.getUserId()).isNull();
        assertThat(saved.getTripParsed()).isTrue();
        assertThat(saved.getDeleted()).isFalse();
    }

    @Test
    void ignoresBotMessageWithoutIdOrText() {
        service.saveBotMessage("-100", null, "текст");
        service.saveBotMessage("-100", 5, "   ");
        service.saveBotMessage(null, 5, "текст");

        verify(logRepo, never()).save(any(Log.class));
    }

    @Test
    void markDeletedSetsFlag() {
        Log existing = log(1L, "текст");
        when(logRepo.findFirstByChatIdAndMessageId("-100", 10)).thenReturn(Optional.of(existing));

        service.markDeleted(-100L, 10);

        assertThat(existing.getDeleted()).isTrue();
        verify(logRepo).save(existing);
    }

    @Test
    void markDeletedIgnoresUnknownMessage() {
        when(logRepo.findFirstByChatIdAndMessageId("-100", 10)).thenReturn(Optional.empty());

        service.markDeleted(-100L, 10);

        verify(logRepo, never()).save(any(Log.class));
    }

    @Test
    void updateVoiceTextWritesRecognizedText() {
        Log existing = log(1L, "");
        when(logRepo.findFirstByChatIdAndMessageId("-100", 10)).thenReturn(Optional.of(existing));

        service.updateVoiceText(-100L, 10, "привет как дела");

        assertThat(existing.getText()).isEqualTo("привет как дела");
        verify(logRepo).save(existing);
    }

    @Test
    void updateVoiceTextIgnoresBlankText() {
        Log existing = log(1L, "");
        when(logRepo.findFirstByChatIdAndMessageId("-100", 10)).thenReturn(Optional.of(existing));

        service.updateVoiceText(-100L, 10, "  ");

        verify(logRepo, never()).save(any(Log.class));
    }

    @Test
    void editsAreGroupedByMessageRow() {
        LogEdit first = edit(1L, "версия 1");
        LogEdit second = edit(1L, "версия 2");
        LogEdit third = edit(2L, "версия 3");
        when(logEditRepo.findByLogIdInOrderByIdAsc(List.of(1L, 2L)))
                .thenReturn(List.of(first, second, third));

        Map<Long, List<LogEdit>> edits = service.findEdits(List.of(1L, 2L));

        assertThat(edits.get(1L)).containsExactly(first, second);
        assertThat(edits.get(2L)).containsExactly(third);
    }

    @Test
    void editsForEmptyPageAreEmpty() {
        assertThat(service.findEdits(List.of())).isEmpty();
        assertThat(service.findEdits(null)).isEmpty();
        verify(logEditRepo, never()).findByLogIdInOrderByIdAsc(any());
    }

    private MessageDTO dto(boolean edited) {
        return MessageDTO.builder()
                .chatId(-100L)
                .chatName("Чат")
                .messageId(10)
                .dateTime(SENT_AT)
                .userId(777L)
                .userName("ivan")
                .userText("новый текст")
                .edited(edited)
                .editDateTime(edited ? LocalDateTime.of(2026, 10, 22, 12, 5) : null)
                .build();
    }

    private Log log(Long id, String text) {
        Log log = new Log();
        log.setId(id);
        log.setChatId("-100");
        log.setMessageId(10);
        log.setText(text);
        log.setDeleted(false);
        return log;
    }

    private LogEdit edit(Long logId, String text) {
        LogEdit edit = new LogEdit();
        edit.setLogId(logId);
        edit.setText(text);
        edit.setEditedAt(LocalDateTime.now());
        return edit;
    }
}
