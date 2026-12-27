package ru.zhendozzz.tgbot.messageStatBot.processor;

import org.telegram.telegrambots.meta.api.objects.Update;

public interface Processor {

    void executeMessage(Update message);

    default void process(Update update) {
        // edited_message — тоже сообщение: его нужно сохранить как правку.
        if (update.hasMessage() || update.hasEditedMessage()) {
            executeMessage(update);
        }

        if (update.hasInlineQuery()) {
            executeInlineMessage(update);
        }

        if (update.hasCallbackQuery()) {
            executeCallbackQuery(update);
        }
    }

    /** Нажатие inline-кнопки. По умолчанию ничего не делаем. */
    default void executeCallbackQuery(Update update) {
    }

    void executeInlineMessage(Update message);
}
