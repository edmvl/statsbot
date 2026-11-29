package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.util.AccessConstants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SuperAdminNotifyServiceTest {

    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final SuperAdminNotifyService service = new SuperAdminNotifyService(messageExecutor);

    @Test
    void sendsMessageToSuperAdminWithUrlButton() {
        service.send("Новая заявка", "https://vk.com/manage/requests?gid=1", "Открыть заявки");

        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(captor.capture());
        SendMessage message = captor.getValue();

        assertThat(message.getChatId()).isEqualTo(String.valueOf(AccessConstants.SUPER_ADMIN_ID));
        assertThat(message.getText()).isEqualTo("Новая заявка");

        InlineKeyboardMarkup markup = (InlineKeyboardMarkup) message.getReplyMarkup();
        assertThat(markup.getKeyboard()).hasSize(1);
        assertThat(markup.getKeyboard().get(0).get(0).getText()).isEqualTo("Открыть заявки");
        assertThat(markup.getKeyboard().get(0).get(0).getUrl())
                .isEqualTo("https://vk.com/manage/requests?gid=1");
    }

    @Test
    void sendsPlainMessageWithoutUrl() {
        service.send("Просто текст", null, null);

        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(captor.capture());

        assertThat(captor.getValue().getReplyMarkup()).isNull();
        assertThat(captor.getValue().getText()).isEqualTo("Просто текст");
    }
}
