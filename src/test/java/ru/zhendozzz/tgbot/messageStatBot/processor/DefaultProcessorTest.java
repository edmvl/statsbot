package ru.zhendozzz.tgbot.messageStatBot.processor;

import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import ru.zhendozzz.tgbot.messageStatBot.handler.InlineMessageHandler;
import ru.zhendozzz.tgbot.messageStatBot.handler.MessageHandler;
import ru.zhendozzz.tgbot.messageStatBot.service.ChallengeService;
import ru.zhendozzz.tgbot.messageStatBot.service.DeleteMyMessagesService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DefaultProcessorTest {

    private final MessageHandler messageHandler = mock(MessageHandler.class);
    private final ChallengeService challengeService = mock(ChallengeService.class);
    private final DeleteMyMessagesService deleteMyMessagesService = mock(DeleteMyMessagesService.class);
    private final DefaultProcessor processor = new DefaultProcessor(
            messageHandler, mock(InlineMessageHandler.class),
            challengeService, deleteMyMessagesService);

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
}
