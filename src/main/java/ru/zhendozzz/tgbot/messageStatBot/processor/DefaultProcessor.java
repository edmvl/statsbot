package ru.zhendozzz.tgbot.messageStatBot.processor;

import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.handler.InlineMessageHandler;
import ru.zhendozzz.tgbot.messageStatBot.handler.MessageHandler;
import ru.zhendozzz.tgbot.messageStatBot.service.AdPaymentService;
import ru.zhendozzz.tgbot.messageStatBot.service.ChallengeService;
import ru.zhendozzz.tgbot.messageStatBot.service.CustomCommandService;
import org.springframework.stereotype.Component;

@Component
public class DefaultProcessor implements Processor {

    private final MessageHandler messageHandler;
    private final InlineMessageHandler inlineMessageHandler;
    private final AdPaymentService adPaymentService;
    private final CustomCommandService customCommandService;
    private final ChallengeService challengeService;

    public DefaultProcessor(MessageHandler messageHandler, InlineMessageHandler inlineMessageHandler,
                            AdPaymentService adPaymentService, CustomCommandService customCommandService,
                            ChallengeService challengeService) {
        this.messageHandler = messageHandler;
        this.inlineMessageHandler = inlineMessageHandler;
        this.adPaymentService = adPaymentService;
        this.customCommandService = customCommandService;
        this.challengeService = challengeService;
    }

    @Override
    public void executeMessage(Update update) {
        messageHandler.choose(update);
    }

    @Override
    public void executePreCheckoutQuery(Update update) {
        String payload = update.getPreCheckoutQuery().getInvoicePayload();
        if (customCommandService.isCustomPayload(payload)) {
            customCommandService.confirmPreCheckout(update.getPreCheckoutQuery());
        } else {
            adPaymentService.confirmPreCheckout(update.getPreCheckoutQuery());
        }
    }

    @Override
    public void executeCallbackQuery(Update update) {
        challengeService.handleCallback(update.getCallbackQuery());
    }

    @Override
    public void executeInlineMessage(Update update) {
        inlineMessageHandler.choose(update);
    }
}
