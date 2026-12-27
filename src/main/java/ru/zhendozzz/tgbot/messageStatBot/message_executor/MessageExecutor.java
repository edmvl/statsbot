package ru.zhendozzz.tgbot.messageStatBot.message_executor;

import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.chatmember.ChatMember;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import ru.zhendozzz.tgbot.messageStatBot.dto.UserAvatar;

import java.io.File;
import java.util.List;

public interface MessageExecutor {

    Integer sendMessage(SendMessage sendMessage);

    Integer sendMessage(String chatId, String text);

    Integer sendMessage(Long chatId, String text);

    Integer sendMessage(String chatId, String text, Integer replyMessageId);

    /**
     * Отправляет вложения с подписью. Возвращает id отправленных сообщений через запятую
     * (для последующего удаления) или {@code null}, если отправить не удалось.
     */
    String sendMediaFiles(String chatId, String caption, List<File> files);

    /**
     * То же, но с inline-клавиатурой под медиа (для кнопки «Нарисовать граффити»).
     */
    String sendMediaFiles(String chatId, String caption, List<File> files,
                          org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup replyMarkup);

    /**
     * Создаёт ссылку на счёт для оплаты звёздами Telegram (валюта XTR).
     *
     * @param title       заголовок счёта и подпись цены
     * @param description описание счёта
     * @param payload     полезная нагрузка, которая вернётся в {@code successful_payment}
     * @param amount      сумма в звёздах
     * @return ссылка на счёт или {@code null} при ошибке
     */
    String createInvoiceLink(String title, String description, String payload, int amount);

    /** Подтверждает предоплату (нужно успеть в течение 10 секунд). */
    void answerPreCheckoutQuery(String queryId, boolean ok, String errorMessage);

    /** Всплывающий ответ на нажатие inline-кнопки. */
    void answerCallbackQuery(String callbackQueryId, String text, boolean showAlert);

    /** Меняет inline-клавиатуру уже отправленного сообщения (например, счётчик участников). */
    void editMessageReplyMarkup(String chatId, Integer messageId, InlineKeyboardMarkup replyMarkup);

    Integer sendMessage(Long chatId, String text, Integer replyMessageId);

    Integer sendMessageWithoutPreview(String chatId, String text);

    void deleteMessage(Long chatId, Integer messageId);

    /** Удаляет сообщение и сообщает, принял ли Telegram запрос. */
    boolean deleteMessageAndCheck(Long chatId, Integer messageId);

    /** Вывести бота из чата (LeaveChat). */
    void leaveChat(Long chatId);

    void banUser(Long chatId, Long userId);

    void banUser(String chatId, String userId);

    /**
     * Снимает бан в чате. Возвращает {@code true}, если Telegram подтвердил операцию.
     */
    boolean unbanUser(Long chatId, Long userId);

    void restrictChatMember(Long chatId, Long userId);

    String getUserStatusInChat(Long chatId, Long userId);

    String getUserStatusInChat(String chatId, String userId);

    /**
     * Полный статус участника чата (creator / administrator / member / restricted / left / kicked)
     * или {@code null}, если получить не удалось.
     */
    ChatMember getUserStatus(String chatId, Long userId);

    /**
     * Данные чата по username ({@code @channel}) — нужны фильтру рекламы, чтобы понять,
     * что в сообщении рекламируют канал, а не упоминают участника.
     *
     * @return чат или {@code null}, если username не резолвится (пользователь, приватный канал)
     */
    Chat getChat(String chatUsername);

    /**
     * Возвращает данные аватара пользователя из Telegram (или {@code null}, если фото нет).
     */
    UserAvatar getUserAvatar(Long userId);

    /**
     * Скачивает файл аватара в файловую систему и возвращает путь к файлу
     * (или {@code null} при ошибке).
     */
    String downloadUserAvatar(Long userId, String fileId);

    /**
     * Отправляет стикер по {@code file_id} (ответом на сообщение, если передан {@code replyMessageId}).
     */
    void sendSticker(Long chatId, String stickerFileId, Integer replyToMessageId);

    /**
     * Создаёт набор стикеров от имени пользователя {@code ownerUserId}.
     *
     * @param emoji эмодзи, который Telegram привязывает к стикеру
     * @return {@code file_id} первого стикера или {@code null}, если Telegram отказал
     */
    String createStickerSet(long ownerUserId, String name, String title, byte[] png, String emoji);

    /**
     * {@code file_id} последнего стикера в наборе (Telegram добавляет новые в конец).
     *
     * @return {@code file_id} или {@code null}, если набор не читается
     */
    String getLastStickerFileId(String packName);

    /** Привязывает набор к панели стикеров супергруппы. */
    boolean setChatStickerSet(Long chatId, String packName);

    /** Данные чата по id (в отличие от {@link #getChat(String)} не добавляет «@»). */
    Chat getChat(Long chatId);

}
