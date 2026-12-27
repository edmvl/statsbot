package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeleteMyMessagesServiceTest {

    private final LogRepo logRepo = mock(LogRepo.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final DeleteMyMessagesService service = new DeleteMyMessagesService(logRepo, messageExecutor);

    DeleteMyMessagesServiceTest() {
        service.useExecutor(Runnable::run);
    }

    @Test
    void commandSendsConfirmationWithoutPrice() {
        service.executeCommand(dto(".удалитьмои"), mock(Update.class));

        verify(messageExecutor).deleteMessageAndCheck(-100L, 10);
        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(sent.capture());
        assertThat(sent.getValue().getText())
                .contains("Удалить все ваши сообщения")
                .doesNotContain("⭐");
        assertThat(sent.getValue().getReplyMarkup()).isNotNull();
    }

    @Test
    void callbackYesDeletesMessagesForAnyUser() {
        when(logRepo.findMessageIdsForDeletion("-100", "1")).thenReturn(List.of(11, 12, 13));
        when(messageExecutor.deleteMessageAndCheck(-100L, 11)).thenReturn(true);
        when(messageExecutor.deleteMessageAndCheck(-100L, 12)).thenReturn(true);
        when(messageExecutor.deleteMessageAndCheck(-100L, 13)).thenReturn(true);

        boolean handled = service.handleCallback(callback("delete_my:yes"));

        assertThat(handled).isTrue();
        verify(messageExecutor).deleteMessage(-100L, 20);
        verify(messageExecutor).deleteMessageAndCheck(-100L, 11);
        verify(messageExecutor).deleteMessageAndCheck(-100L, 12);
        verify(messageExecutor).deleteMessageAndCheck(-100L, 13);
        verify(logRepo).markDeleted("-100", "1", List.of(11, 12, 13));
        verify(messageExecutor).sendMessage(eq(-100L), contains("удалено 3"));
    }

    @Test
    void callbackNoCancelsWithoutDeleting() {
        boolean handled = service.handleCallback(callback("delete_my:no"));

        assertThat(handled).isTrue();
        verify(messageExecutor).answerCallbackQuery("cb", "Отменено", false);
        verify(messageExecutor).deleteMessage(-100L, 20);
        verify(logRepo, never()).findMessageIdsForDeletion(anyString(), anyString());
    }

    @Test
    void otherCallbackIsNotHandled() {
        CallbackQuery query = new CallbackQuery();
        query.setData("other:1");

        assertThat(service.handleCallback(query)).isFalse();
        verify(messageExecutor, never()).answerCallbackQuery(anyString(), anyString(), anyBoolean());
    }

    private CallbackQuery callback(String data) {
        User user = new User(1L, "Иван", false);
        Message message = new Message();
        message.setChat(new Chat(-100L, "group"));
        message.setMessageId(20);
        CallbackQuery query = new CallbackQuery();
        query.setId("cb");
        query.setData(data);
        query.setFrom(user);
        query.setMessage(message);
        return query;
    }

    private MessageDTO dto(String text) {
        return MessageDTO.builder()
                .chatId(-100L)
                .messageId(10)
                .userId(1L)
                .userText(text)
                .build();
    }
}
