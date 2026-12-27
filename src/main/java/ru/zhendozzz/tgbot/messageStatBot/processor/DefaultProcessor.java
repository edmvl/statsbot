package ru.zhendozzz.tgbot.messageStatBot.processor;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.handler.InlineMessageHandler;
import ru.zhendozzz.tgbot.messageStatBot.handler.MessageHandler;
import ru.zhendozzz.tgbot.messageStatBot.service.ChallengeService;
import ru.zhendozzz.tgbot.messageStatBot.service.DeleteMyMessagesService;

@Component
public class DefaultProcessor implements Processor {

    private final MessageHandler messageHandler;
    private final InlineMessageHandler inlineMessageHandler;
    private final ChallengeService challengeService;
    private final DeleteMyMessagesService deleteMyMessagesService;

    public DefaultProcessor(MessageHandler messageHandler, InlineMessageHandler inlineMessageHandler,
                            ChallengeService challengeService,
                            DeleteMyMessagesService deleteMyMessagesService) {
        this.messageHandler = messageHandler;
        this.inlineMessageHandler = inlineMessageHandler;
        this.challengeService = challengeService;
        this.deleteMyMessagesService = deleteMyMessagesService;
    }

    @Override
    public void executeMessage(Update update) {
        messageHandler.choose(update);
    }

    @Override
    public void executeCallbackQuery(Update update) {
        if (!deleteMyMessagesService.handleCallback(update.getCallbackQuery())) {
            challengeService.handleCallback(update.getCallbackQuery());
        }
    }

    @Override
    public void executeInlineMessage(Update update) {
        inlineMessageHandler.choose(update);
    }
}
