package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class GraffitiCommandServiceTest {

    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final GraffitiCommandService service = new GraffitiCommandService(messageExecutor);

    GraffitiCommandServiceTest() {
        ReflectionTestUtils.setField(service, "botUsername", "test_bot");
    }

    @Test
    void commandInGroupSendsButtonWithChatLaunchParam() {
        service.executeCommand(dto(-100L), mock(Update.class));

        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(sent.capture());
        InlineKeyboardButton button = button(sent.getValue());
        assertThat(button.getText()).isEqualTo("Нарисовать свое граффити");
        assertThat(button.getUrl()).contains("startapp=graffiti_-100");
    }

    @Test
    void commandInPrivateSendsDmLaunchParam() {
        service.executeCommand(dto(1L), mock(Update.class));

        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(sent.capture());
        assertThat(button(sent.getValue()).getUrl()).contains("startapp=graffiti_dm");
    }

    private InlineKeyboardButton button(SendMessage message) {
        InlineKeyboardMarkup markup = (InlineKeyboardMarkup) message.getReplyMarkup();
        return markup.getKeyboard().get(0).get(0);
    }

    private MessageDTO dto(Long chatId) {
        return MessageDTO.builder()
                .chatId(chatId)
                .messageId(10)
                .userId(1L)
                .userText(".граффити")
                .build();
    }
}
