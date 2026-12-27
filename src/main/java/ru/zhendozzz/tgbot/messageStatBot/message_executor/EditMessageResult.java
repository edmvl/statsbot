package ru.zhendozzz.tgbot.messageStatBot.message_executor;

/** Результат попытки изменить текст уже отправленного сообщения. */
public enum EditMessageResult {
    /** Текст изменён (или Telegram ответил, что менять нечего). */
    EDITED,

    /** Сообщение не найдено, удалено или его нельзя редактировать. */
    NOT_FOUND,

    /** Ошибка Telegram или сети. */
    FAILED
}
