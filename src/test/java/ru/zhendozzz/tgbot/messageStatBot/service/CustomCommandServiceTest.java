package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.payments.PreCheckoutQuery;
import org.telegram.telegrambots.meta.api.objects.payments.SuccessfulPayment;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.CustomCommand;
import ru.zhendozzz.tgbot.messageStatBot.entity.CustomCommandOrder;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.CustomCommandOrderRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.CustomCommandRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.AccessConstants;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomCommandServiceTest {

    private final CustomCommandRepo commandRepo = mock(CustomCommandRepo.class);
    private final CustomCommandOrderRepo orderRepo = mock(CustomCommandOrderRepo.class);
    private final ChatActionService chatActionService = mock(ChatActionService.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final CustomCommandService service = new CustomCommandService(
            commandRepo, orderRepo, chatActionService, messageExecutor);

    @Test
    void addCommandCreatesOrderAndInvoice() {
        when(orderRepo.findFirstByChatIdAndCommandNameIgnoreCaseAndStatusOrderByIdDesc(
                "-100", "привет", CustomCommandOrder.STATUS_PENDING)).thenReturn(Optional.empty());
        doAnswer(invocation -> {
            CustomCommandOrder order = invocation.getArgument(0);
            order.setId(42L);
            return order;
        }).when(orderRepo).save(any(CustomCommandOrder.class));
        when(messageExecutor.createInvoiceLink(anyString(), anyString(), eq("cc:42"), eq(10)))
                .thenReturn("https://t.me/$test");

        service.executeCommand(dto(".добавитькоманду привет Привет, мир!"), mock(Update.class));

        ArgumentCaptor<CustomCommandOrder> saved = ArgumentCaptor.forClass(CustomCommandOrder.class);
        verify(orderRepo).save(saved.capture());
        assertThat(saved.getValue().getCommandName()).isEqualTo("привет");
        assertThat(saved.getValue().getResponseText()).isEqualTo("Привет, мир!");
        assertThat(saved.getValue().getAmount()).isEqualTo(10);
        verify(messageExecutor).sendMessage(eq(-100L), contains("https://t.me/$test"), eq(10));
    }

    @Test
    void paidCommandRespondsOnlyToPayer() {
        CustomCommand command = new CustomCommand();
        command.setCommandName("привет");
        command.setResponseText("Привет, мир!");
        command.setCreatedBy("1");
        when(commandRepo.findFirstByChatIdAndCommandNameIgnoreCase("-100", "привет"))
                .thenReturn(Optional.of(command));

        service.executeCommand(dto(".привет", 2L), mock(Update.class));

        verify(messageExecutor, never()).sendMessage(-100L, "Привет, мир!", 10);

        service.executeCommand(dto(".привет", 1L), mock(Update.class));

        verify(messageExecutor).sendMessage(-100L, "Привет, мир!", 10);
    }

    @Test
    void successfulPaymentActivatesCommand() {
        CustomCommandOrder order = order();
        when(orderRepo.findById(42L)).thenReturn(Optional.of(order));
        when(commandRepo.existsByChatIdAndCommandNameIgnoreCase("-100", "привет")).thenReturn(false);

        SuccessfulPayment payment = mock(SuccessfulPayment.class);
        when(payment.getInvoicePayload()).thenReturn("cc:42");
        when(payment.getTotalAmount()).thenReturn(10);
        when(payment.getTelegramPaymentChargeId()).thenReturn("charge");
        Message message = mock(Message.class);
        when(message.hasSuccessfulPayment()).thenReturn(true);
        when(message.getSuccessfulPayment()).thenReturn(payment);
        Update update = mock(Update.class);
        when(update.getMessage()).thenReturn(message);

        service.processMessage(dto(".привет"), update);

        ArgumentCaptor<CustomCommand> saved = ArgumentCaptor.forClass(CustomCommand.class);
        verify(commandRepo).save(saved.capture());
        assertThat(saved.getValue().getCommandName()).isEqualTo("привет");
        assertThat(saved.getValue().getResponseText()).isEqualTo("Привет, мир!");
        assertThat(saved.getValue().getCreatedBy()).isEqualTo("1");
        assertThat(order.getStatus()).isEqualTo(CustomCommandOrder.STATUS_PAID);
        assertThat(order.getChargeId()).isEqualTo("charge");
        verify(messageExecutor).sendMessage(eq("-100"), contains("добавлена"));
    }

    @Test
    void superAdminCreatesCommandForFree() {
        when(orderRepo.findFirstByChatIdAndCommandNameIgnoreCaseAndStatusOrderByIdDesc(
                "-100", "привет", CustomCommandOrder.STATUS_PENDING)).thenReturn(Optional.empty());

        service.executeCommand(
                dto(".добавитькоманду привет Привет, мир!", AccessConstants.SUPER_ADMIN_ID),
                mock(Update.class));

        verify(orderRepo, never()).save(any());
        verify(messageExecutor, never()).createInvoiceLink(anyString(), anyString(), anyString(), anyInt());
        ArgumentCaptor<CustomCommand> saved = ArgumentCaptor.forClass(CustomCommand.class);
        verify(commandRepo).save(saved.capture());
        assertThat(saved.getValue().getCreatedBy())
                .isEqualTo(String.valueOf(AccessConstants.SUPER_ADMIN_ID));
        verify(messageExecutor).sendMessage(eq(-100L), contains("бесплатно"), eq(10));
    }

    @Test
    void preCheckoutAcceptsOnlyPendingOrder() {
        CustomCommandOrder order = order();
        when(orderRepo.findById(42L)).thenReturn(Optional.of(order));
        PreCheckoutQuery query = mock(PreCheckoutQuery.class);
        when(query.getId()).thenReturn("q1");
        when(query.getInvoicePayload()).thenReturn("cc:42");
        when(query.getTotalAmount()).thenReturn(10);
        when(query.getCurrency()).thenReturn("XTR");

        service.confirmPreCheckout(query);

        verify(messageExecutor).answerPreCheckoutQuery("q1", true, null);
    }

    @Test
    void reservedNameIsRejectedBeforeInvoice() {
        service.executeCommand(dto(".добавитькоманду топ Топ!"), mock(Update.class));

        verify(orderRepo, never()).save(any());
        verify(messageExecutor).sendMessage(eq(-100L), contains("служебной"), eq(10));
    }

    private CustomCommandOrder order() {
        CustomCommandOrder order = new CustomCommandOrder();
        order.setId(42L);
        order.setChatId("-100");
        order.setCreatorId("1");
        order.setCommandName("привет");
        order.setResponseText("Привет, мир!");
        order.setAmount(10);
        order.setStatus(CustomCommandOrder.STATUS_PENDING);
        order.setCreatedAt(LocalDateTime.now());
        return order;
    }

    private MessageDTO dto(String text) {
        return dto(text, 1L);
    }

    private MessageDTO dto(String text, Long userId) {
        return MessageDTO.builder()
                .chatId(-100L)
                .messageId(10)
                .userId(userId)
                .userText(text)
                .build();
    }
}
