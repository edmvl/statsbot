package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.payments.PreCheckoutQuery;
import org.telegram.telegrambots.meta.api.objects.payments.SuccessfulPayment;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.DeleteMyMessagesOrder;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.DeleteMyMessagesOrderRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeleteMyMessagesServiceTest {

    private final LogRepo logRepo = mock(LogRepo.class);
    private final DeleteMyMessagesOrderRepo orderRepo = mock(DeleteMyMessagesOrderRepo.class);
    private final ChatAdminService chatAdminService = mock(ChatAdminService.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final DeleteMyMessagesService service =
            new DeleteMyMessagesService(logRepo, orderRepo, chatAdminService, messageExecutor);

    DeleteMyMessagesServiceTest() {
        service.useExecutor(Runnable::run);
    }

    @Test
    void commandSendsConfirmation() {
        service.executeCommand(dto(".удалитьмои"), mock(Update.class));

        verify(messageExecutor).deleteMessageAndCheck(-100L, 10);
        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(sent.capture());
        assertThat(sent.getValue().getText()).contains("Удалить все ваши сообщения");
        assertThat(sent.getValue().getReplyMarkup()).isNotNull();
    }

    @Test
    void callbackYesDeletesMessagesAndReports() {
        when(chatAdminService.isAdmin(-100L, 1L)).thenReturn(true);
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
    void ordinaryUserGetsTenStarInvoice() {
        when(chatAdminService.isAdmin(-100L, 1L)).thenReturn(false);
        when(orderRepo.findFirstByChatIdAndUserIdAndStatusOrderByIdDesc(
                "-100", "1", DeleteMyMessagesOrder.STATUS_PENDING)).thenReturn(Optional.empty());
        doAnswer(invocation -> {
            DeleteMyMessagesOrder order = invocation.getArgument(0);
            order.setId(42L);
            return order;
        }).when(orderRepo).save(any(DeleteMyMessagesOrder.class));
        when(messageExecutor.createInvoiceLink(anyString(), anyString(), eq("dm:42"), eq(10)))
                .thenReturn("https://t.me/$delete");

        boolean handled = service.handleCallback(callback("delete_my:yes"));

        assertThat(handled).isTrue();
        verify(messageExecutor).answerCallbackQuery("cb", "Оплатите 10 ⭐", true);
        verify(messageExecutor).sendMessage(eq(-100L), contains("10 ⭐"));
        verify(logRepo, never()).findMessageIdsForDeletion(anyString(), anyString());
        verify(messageExecutor, never()).deleteMessageAndCheck(any(), any());
    }

    @Test
    void successfulPaymentStartsCleanup() {
        DeleteMyMessagesOrder order = new DeleteMyMessagesOrder();
        order.setId(42L);
        order.setChatId("-100");
        order.setUserId("1");
        order.setAmount(10);
        order.setStatus(DeleteMyMessagesOrder.STATUS_PENDING);
        order.setCreatedAt(LocalDateTime.now());
        when(orderRepo.findById(42L)).thenReturn(Optional.of(order));
        when(logRepo.findMessageIdsForDeletion("-100", "1")).thenReturn(List.of(11));
        when(messageExecutor.deleteMessageAndCheck(-100L, 11)).thenReturn(true);

        SuccessfulPayment payment = mock(SuccessfulPayment.class);
        when(payment.getInvoicePayload()).thenReturn("dm:42");
        when(payment.getTotalAmount()).thenReturn(10);
        when(payment.getTelegramPaymentChargeId()).thenReturn("charge");
        Message message = mock(Message.class);
        when(message.hasSuccessfulPayment()).thenReturn(true);
        when(message.getSuccessfulPayment()).thenReturn(payment);
        Update update = mock(Update.class);
        when(update.getMessage()).thenReturn(message);

        service.processMessage(dto(".удалитьмои"), update);

        assertThat(order.getStatus()).isEqualTo(DeleteMyMessagesOrder.STATUS_PAID);
        verify(orderRepo).save(order);
        verify(logRepo).findMessageIdsForDeletion("-100", "1");
        verify(messageExecutor).deleteMessageAndCheck(-100L, 11);
        verify(messageExecutor).sendMessage(eq(-100L), contains("удалено 1"));
    }

    @Test
    void preCheckoutAcceptsPendingInvoice() {
        DeleteMyMessagesOrder order = new DeleteMyMessagesOrder();
        order.setId(42L);
        order.setStatus(DeleteMyMessagesOrder.STATUS_PENDING);
        when(orderRepo.findById(42L)).thenReturn(Optional.of(order));
        PreCheckoutQuery query = mock(PreCheckoutQuery.class);
        when(query.getId()).thenReturn("q1");
        when(query.getInvoicePayload()).thenReturn("dm:42");
        when(query.getTotalAmount()).thenReturn(10);
        when(query.getCurrency()).thenReturn("XTR");

        service.confirmPreCheckout(query);

        verify(messageExecutor).answerPreCheckoutQuery("q1", true, null);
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
