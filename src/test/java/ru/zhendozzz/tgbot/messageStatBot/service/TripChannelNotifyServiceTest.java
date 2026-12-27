package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import ru.zhendozzz.tgbot.messageStatBot.dto.TgMessage;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.EditMessageResult;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TripChannelNotifyServiceTest {

    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final TripChannelNotifyService service =
            new TripChannelNotifyService(messageExecutor, settingsService);

    @Test
    void sendsToTripChannel() {
        when(settingsService.findTripChannelId()).thenReturn("-100123");
        when(messageExecutor.sendMessage("-100123", "Текст")).thenReturn(42);

        TgMessage message = service.send("Текст");

        assertThat(message.chatId()).isEqualTo(-100123L);
        assertThat(message.messageId()).isEqualTo(42);
    }

    @Test
    void deletesMessageFromTripChannel() {
        when(settingsService.findTripChannelId()).thenReturn("-100123");

        service.delete(-100123L, 42);

        verify(messageExecutor).deleteMessage(-100123L, 42);
    }

    @Test
    void rejectsDeletionFromAnotherChat() {
        when(settingsService.findTripChannelId()).thenReturn("-100123");

        assertThatThrownBy(() -> service.delete(-100999L, 42))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failsWhenTripChannelIsNotConfigured() {
        when(settingsService.findTripChannelId()).thenReturn(null);

        assertThatThrownBy(() -> service.send("Текст"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void editsMessageInTripChannel() {
        when(settingsService.findTripChannelId()).thenReturn("-100123");
        when(messageExecutor.editMessage("-100123", 42, "Новый текст"))
                .thenReturn(EditMessageResult.EDITED);

        EditMessageResult result = service.edit(-100123L, 42, "Новый текст");

        assertThat(result).isEqualTo(EditMessageResult.EDITED);
        verify(messageExecutor).editMessage("-100123", 42, "Новый текст");
    }

    @Test
    void rejectsEditingMessageFromAnotherChat() {
        when(settingsService.findTripChannelId()).thenReturn("-100123");

        assertThatThrownBy(() -> service.edit(-100999L, 42, "Новый текст"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
