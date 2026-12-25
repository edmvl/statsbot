package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlacklistEntry;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BlacklistNotifyServiceTest {

    private final SettingsService settingsService = mock(SettingsService.class);
    private final BlacklistService blacklistService = mock(BlacklistService.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final BlacklistNotifyService service =
            new BlacklistNotifyService(settingsService, blacklistService, messageExecutor);

    @Test
    void repliesInPrivateChatOnMatch() {
        Update update = update("private");
        MessageDTO dto = MessageDTO.builder()
                .chatId(42L).messageId(7).userId(777L).userText("мой телефон 8 912 345-67-89")
                .build();
        BlacklistEntry entry = entry(10L);

        when(blacklistService.findMatches(eq("777"), anyString())).thenReturn(List.of(entry));

        service.processMessage(dto, update);

        verify(messageExecutor).sendMessage(eq(42L), contains("доске позора"), eq(7));
    }

    @Test
    void repliesInTripChat() {
        Update update = update("supergroup");
        MessageDTO dto = MessageDTO.builder()
                .chatId(-100L).messageId(8).userId(1L).userText("машина а123вс116")
                .build();
        when(settingsService.findTripChannelId()).thenReturn("-100");
        when(blacklistService.findMatches(eq("1"), anyString())).thenReturn(List.of(entry(10L)));

        service.processMessage(dto, update);

        verify(messageExecutor).sendMessage(eq(-100L), contains("доске позора"), eq(8));
    }

    @Test
    void doesNotCheckOtherChats() {
        Update update = update("supergroup");
        MessageDTO dto = MessageDTO.builder()
                .chatId(-200L).messageId(9).userId(1L).userText("8 912 345-67-89")
                .build();
        when(settingsService.findTripChannelId()).thenReturn("-100");

        service.processMessage(dto, update);

        verify(blacklistService, never()).findMatches(any(), any());
        verify(messageExecutor, never()).sendMessage(anyLong(), anyString(), any());
    }

    @Test
    void formatsLinksWithoutDuplicates() {
        BlacklistEntry first = entry(10L);
        BlacklistEntry second = entry(10L);

        String text = service.formatReply(List.of(first, second));

        assertThat(text)
                .contains("доске позора")
                .contains("https://api.zhendozzz.ru/app/feedback-chat/10")
                .containsOnlyOnce("feedback-chat/10");
    }

    private Update update(String chatType) {
        Update update = mock(Update.class);
        Message message = mock(Message.class);
        Chat chat = mock(Chat.class);
        User from = mock(User.class);
        when(update.getMessage()).thenReturn(message);
        when(message.getChat()).thenReturn(chat);
        when(message.getFrom()).thenReturn(from);
        when(chat.getType()).thenReturn(chatType);
        when(from.getIsBot()).thenReturn(false);
        return update;
    }

    private BlacklistEntry entry(Long feedbackId) {
        BlacklistEntry entry = new BlacklistEntry();
        entry.setTargetUserId("777");
        entry.setPhone("9123456789");
        entry.setCarNumber("А123ВС116");
        entry.setFeedbackId(feedbackId);
        return entry;
    }
}
