package ru.zhendozzz.tgbot.messageStatBot.processor;

import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.payments.PreCheckoutQuery;
import ru.zhendozzz.tgbot.messageStatBot.handler.InlineMessageHandler;
import ru.zhendozzz.tgbot.messageStatBot.handler.MessageHandler;
import ru.zhendozzz.tgbot.messageStatBot.service.AdPaymentService;
import ru.zhendozzz.tgbot.messageStatBot.service.ChallengeService;
import ru.zhendozzz.tgbot.messageStatBot.service.CustomCommandService;
import ru.zhendozzz.tgbot.messageStatBot.service.DeleteMyMessagesService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefaultProcessorTest {

    private final MessageHandler messageHandler = mock(MessageHandler.class);
    private final AdPaymentService adPaymentService = mock(AdPaymentService.class);
    private final CustomCommandService customCommandService = mock(CustomCommandService.class);
    private final ChallengeService challengeService = mock(ChallengeService.class);
    private final DeleteMyMessagesService deleteMyMessagesService = mock(DeleteMyMessagesService.class);
    private final DefaultProcessor processor = new DefaultProcessor(
            messageHandler, mock(InlineMessageHandler.class), adPaymentService,
            customCommandService, challengeService, deleteMyMessagesService);

    @Test
    void passesEditedMessageToHandler() {
        // edited_message — отдельный тип апдейта; раньше он терялся до обработчика.
        Update update = new Update();
        Message message = new Message();
        message.setMessageId(5);
        update.setEditedMessage(message);

        processor.process(update);

        verify(messageHandler).choose(update);
    }

    @Test
    void passesRegularMessageToHandler() {
        Update update = new Update();
        update.setMessage(new Message());

        processor.process(update);

        verify(messageHandler).choose(update);
    }

    @Test
    void ignoresUpdatesWithoutMessage() {
        processor.process(new Update());

        verify(messageHandler, never()).choose(any());
    }

    @Test
    void routesCallbackQueryToChallengeService() {
        Update update = new Update();
        CallbackQuery query = new CallbackQuery();
        query.setId("cb1");
        update.setCallbackQuery(query);

        processor.process(update);

        verify(challengeService).handleCallback(query);
    }

    @Test
    void routesDeleteInvoiceToDeleteService() {
        Update update = new Update();
        PreCheckoutQuery query = new PreCheckoutQuery();
        query.setInvoicePayload("dm:42");
        update.setPreCheckoutQuery(query);
        when(deleteMyMessagesService.isDeletePayload("dm:42")).thenReturn(true);

        processor.process(update);

        verify(deleteMyMessagesService).confirmPreCheckout(query);
        verify(customCommandService, never()).confirmPreCheckout(any());
        verify(adPaymentService, never()).confirmPreCheckout(any());
    }

    @Test
    void routesCustomInvoiceToCustomPaymentService() {
        Update update = new Update();
        PreCheckoutQuery query = new PreCheckoutQuery();
        query.setInvoicePayload("cc:42");
        update.setPreCheckoutQuery(query);
        when(customCommandService.isCustomPayload("cc:42")).thenReturn(true);

        processor.process(update);

        verify(customCommandService).confirmPreCheckout(query);
        verify(adPaymentService, never()).confirmPreCheckout(any());
    }

    @Test
    void routesAdInvoiceToAdPaymentService() {
        Update update = new Update();
        PreCheckoutQuery query = new PreCheckoutQuery();
        query.setInvoicePayload("ad:42");
        update.setPreCheckoutQuery(query);
        when(customCommandService.isCustomPayload("ad:42")).thenReturn(false);

        processor.process(update);

        verify(adPaymentService).confirmPreCheckout(query);
        verify(customCommandService, never()).confirmPreCheckout(any());
    }
}
