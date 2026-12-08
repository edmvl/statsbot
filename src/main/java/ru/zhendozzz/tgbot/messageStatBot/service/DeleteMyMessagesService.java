package ru.zhendozzz.tgbot.messageStatBot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.MaybeInaccessibleMessage;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.payments.PreCheckoutQuery;
import org.telegram.telegrambots.meta.api.objects.payments.SuccessfulPayment;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.DeleteMyMessagesOrder;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.DeleteMyMessagesOrderRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * {@code .удалитьмои} — удаление всех известных боту сообщений пользователя в чате.
 *
 * <p>Удаление идёт в фоне, чтобы не блокировать long polling; Telegram ограничивает
 * частоту запросов, поэтому между удалениями есть небольшая пауза. Старые сообщения
 * или отсутствие права {@code can_delete_messages} дают ошибку — они попадают в итог.</p>
 *
 * <p>Обычному пользователю операция стоит 10 звёзд; супер-админ и админы чата
 * удаляют бесплатно.</p>
 */
@Slf4j
@Service
public class DeleteMyMessagesService implements CommandExecutable, NeedProcessMessage {

    public static final String PAYLOAD_PREFIX = "dm:";
    public static final int PRICE = 10;

    private static final String CALLBACK_PREFIX = "delete_my:";
    private static final String CALLBACK_YES = CALLBACK_PREFIX + "yes";
    private static final String CALLBACK_NO = CALLBACK_PREFIX + "no";
    private static final long DELETE_DELAY_MS = 60L;

    private final LogRepo logRepo;
    private final DeleteMyMessagesOrderRepo orderRepo;
    private final ChatAdminService chatAdminService;
    private final MessageExecutor messageExecutor;
    private final Set<String> running = ConcurrentHashMap.newKeySet();

    private Executor executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "delete-my-messages");
        thread.setDaemon(true);
        return thread;
    });

    public DeleteMyMessagesService(LogRepo logRepo,
                                   DeleteMyMessagesOrderRepo orderRepo,
                                   ChatAdminService chatAdminService,
                                   MessageExecutor messageExecutor) {
        this.logRepo = logRepo;
        this.orderRepo = orderRepo;
        this.chatAdminService = chatAdminService;
        this.messageExecutor = messageExecutor;
    }

    /** Для тестов: синхронный executor вместо фонового. */
    void useExecutor(Executor executor) {
        this.executor = executor;
    }

    @Override
    public void executeCommand(MessageDTO messageDTO, Update update) {
        if (Objects.isNull(messageDTO) || Objects.isNull(messageDTO.getChatId())
                || Objects.isNull(messageDTO.getUserText())
                || !startsWithCommand(messageDTO.getUserText().trim(),
                        BotCommands.DELETE_MY_MESSAGES.getCommand())) {
            return;
        }
        boolean commandDeleted = messageExecutor.deleteMessageAndCheck(
                messageDTO.getChatId(), messageDTO.getMessageId());
        if (commandDeleted) {
            markCommandDeleted(messageDTO);
        }

        SendMessage confirmation = new SendMessage();
        confirmation.setChatId(messageDTO.getChatId());
        confirmation.setText("Удалить все ваши сообщения в этом чате?\n"
                + "Бот удалит всё, что сохранил в истории. Это необратимо.\n"
                + "Стоимость — " + PRICE + " ⭐, админам чата бесплатно.");
        confirmation.setReplyMarkup(confirmationKeyboard());
        messageExecutor.sendMessage(confirmation);
    }

    /** Команда уже удалена — помечаем её в истории, чтобы не считать ошибкой при очистке. */
    private void markCommandDeleted(MessageDTO messageDTO) {
        if (Objects.isNull(messageDTO.getMessageId())) {
            return;
        }
        logRepo.findFirstByChatIdAndMessageId(String.valueOf(messageDTO.getChatId()), messageDTO.getMessageId())
                .ifPresent(log -> {
                    log.setDeleted(true);
                    logRepo.save(log);
                });
    }

    /** Возвращает {@code true}, если callback относился к этой команде. */
    public boolean handleCallback(CallbackQuery query) {
        if (Objects.isNull(query) || Objects.isNull(query.getData())
                || !query.getData().startsWith(CALLBACK_PREFIX)) {
            return false;
        }
        MaybeInaccessibleMessage message = query.getMessage();
        if (Objects.isNull(message) || Objects.isNull(message.getChatId())
                || Objects.isNull(query.getFrom())
                || Objects.isNull(query.getFrom().getId())) {
            messageExecutor.answerCallbackQuery(query.getId(), "Не удалось определить чат", true);
            return true;
        }
        Long chatId = message.getChatId();
        Long userId = query.getFrom().getId();

        if (CALLBACK_NO.equals(query.getData())) {
            messageExecutor.answerCallbackQuery(query.getId(), "Отменено", false);
            deleteConfirmation(message);
            return true;
        }
        if (!CALLBACK_YES.equals(query.getData())) {
            messageExecutor.answerCallbackQuery(query.getId(), "Кнопка устарела", true);
            return true;
        }

        deleteConfirmation(message);
        if (chatAdminService.isAdmin(chatId, userId)) {
            messageExecutor.answerCallbackQuery(query.getId(), "Удаляю ваши сообщения…", false);
            startCleanup(chatId, userId);
        } else {
            startPaidCleanup(chatId, userId, query.getId());
        }
        return true;
    }

    private void deleteConfirmation(MaybeInaccessibleMessage message) {
        if (Objects.nonNull(message.getMessageId())) {
            messageExecutor.deleteMessage(message.getChatId(), message.getMessageId());
        }
    }

    private void startPaidCleanup(Long chatId, Long userId, String callbackId) {
        String chatKey = String.valueOf(chatId);
        String userKey = String.valueOf(userId);
        Optional<DeleteMyMessagesOrder> pending = orderRepo
                .findFirstByChatIdAndUserIdAndStatusOrderByIdDesc(
                        chatKey, userKey, DeleteMyMessagesOrder.STATUS_PENDING);
        if (pending.isPresent()) {
            messageExecutor.answerCallbackQuery(callbackId, "Счёт уже ожидает оплаты", true);
            messageExecutor.sendMessage(chatId, "Счёт на удаление уже создан. Завершите оплату.");
            return;
        }

        DeleteMyMessagesOrder order = new DeleteMyMessagesOrder();
        order.setChatId(chatKey);
        order.setUserId(userKey);
        order.setAmount(PRICE);
        order.setStatus(DeleteMyMessagesOrder.STATUS_PENDING);
        order.setCreatedAt(LocalDateTime.now());
        orderRepo.save(order);

        String link = messageExecutor.createInvoiceLink(
                "Удаление сообщений",
                "Удаление ваших сообщений в этом чате",
                PAYLOAD_PREFIX + order.getId(),
                PRICE);
        if (Objects.isNull(link)) {
            orderRepo.delete(order);
            messageExecutor.answerCallbackQuery(callbackId, "Не удалось создать счёт", true);
            return;
        }
        messageExecutor.answerCallbackQuery(callbackId, "Оплатите 10 ⭐", true);
        messageExecutor.sendMessage(chatId,
                "Удаление всех ваших сообщений в этом чате — " + PRICE + " ⭐.\n"
                        + "После оплаты бот сразу начнёт удаление.\n\n"
                        + "Оплатить: " + link);
    }

    public boolean isDeletePayload(String payload) {
        return Objects.nonNull(payload) && payload.startsWith(PAYLOAD_PREFIX);
    }

    public void confirmPreCheckout(PreCheckoutQuery query) {
        if (Objects.isNull(query)) {
            return;
        }
        Optional<DeleteMyMessagesOrder> order = orderFromPayload(query.getInvoicePayload());
        boolean ok = order.isPresent()
                && DeleteMyMessagesOrder.STATUS_PENDING.equals(order.get().getStatus())
                && Integer.valueOf(PRICE).equals(query.getTotalAmount())
                && "XTR".equals(query.getCurrency());
        messageExecutor.answerPreCheckoutQuery(query.getId(), ok,
                ok ? null : "Счёт не актуален");
    }

    @Override
    public void processMessage(MessageDTO messageDTO, Update update) {
        Message message = Objects.nonNull(update) ? update.getMessage() : null;
        if (Objects.isNull(message) || !message.hasSuccessfulPayment()) {
            return;
        }
        SuccessfulPayment payment = message.getSuccessfulPayment();
        if (Objects.isNull(payment) || !isDeletePayload(payment.getInvoicePayload())) {
            return;
        }
        Optional<DeleteMyMessagesOrder> found = orderFromPayload(payment.getInvoicePayload());
        if (found.isEmpty()) {
            log.warn("Удаление сообщений: оплата по неизвестному счёту {}", payment.getInvoicePayload());
            return;
        }
        DeleteMyMessagesOrder order = found.get();
        if (DeleteMyMessagesOrder.STATUS_PAID.equals(order.getStatus())) {
            return;
        }
        if (!Integer.valueOf(PRICE).equals(payment.getTotalAmount())) {
            log.warn("Удаление сообщений: неверная сумма {} по счёту {}",
                    payment.getTotalAmount(), order.getId());
            return;
        }
        order.setStatus(DeleteMyMessagesOrder.STATUS_PAID);
        order.setChargeId(payment.getTelegramPaymentChargeId());
        order.setPaidAt(LocalDateTime.now());
        orderRepo.save(order);

        messageExecutor.sendMessage(order.getChatId(), "✅ Оплата получена. Удаляю ваши сообщения…");
        try {
            startCleanup(Long.valueOf(order.getChatId()), Long.valueOf(order.getUserId()));
        } catch (NumberFormatException e) {
            log.error("Удаление сообщений: некорректный chat/user в заказе {}", order.getId());
        }
    }

    private Optional<DeleteMyMessagesOrder> orderFromPayload(String payload) {
        if (!isDeletePayload(payload)) {
            return Optional.empty();
        }
        try {
            return orderRepo.findById(Long.valueOf(payload.substring(PAYLOAD_PREFIX.length())));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private void startCleanup(Long chatId, Long userId) {
        String key = chatId + ":" + userId;
        if (!running.add(key)) {
            messageExecutor.sendMessage(chatId, "Удаление уже выполняется.");
            return;
        }
        executor.execute(() -> {
            try {
                deleteAll(chatId, userId);
            } catch (Exception e) {
                log.error("Не удалось удалить сообщения {} в чате {}: {}", userId, chatId, e.getMessage());
                messageExecutor.sendMessage(chatId, "Не удалось завершить удаление. Попробуйте позже.");
            } finally {
                running.remove(key);
            }
        });
    }

    void deleteAll(Long chatId, Long userId) {
        String chatKey = String.valueOf(chatId);
        String userKey = String.valueOf(userId);
        List<Integer> messageIds = logRepo.findMessageIdsForDeletion(chatKey, userKey);
        if (messageIds.isEmpty()) {
            messageExecutor.sendMessage(chatId, "Сообщений для удаления не найдено.");
            return;
        }

        int deleted = 0;
        List<Integer> successfullyDeleted = new ArrayList<>();
        for (Integer messageId : messageIds) {
            if (messageExecutor.deleteMessageAndCheck(chatId, messageId)) {
                deleted++;
                successfullyDeleted.add(messageId);
            }
            try {
                Thread.sleep(DELETE_DELAY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (!successfullyDeleted.isEmpty()) {
            try {
                logRepo.markDeleted(chatKey, userKey, successfullyDeleted);
            } catch (Exception e) {
                log.warn("Не удалось отметить удалённые сообщения: {}", e.getMessage());
            }
        }

        int failed = messageIds.size() - deleted;
        StringBuilder result = new StringBuilder("Готово: удалено ").append(deleted).append(".");
        if (failed > 0) {
            result.append("\nНе удалось удалить ").append(failed)
                    .append(" — возможно, сообщения старше 48 часов или у бота нет права удалять сообщения.");
        }
        messageExecutor.sendMessage(chatId, result.toString());
    }

    private InlineKeyboardMarkup confirmationKeyboard() {
        InlineKeyboardButton yes = new InlineKeyboardButton();
        yes.setText("Да, удалить");
        yes.setCallbackData(CALLBACK_YES);
        InlineKeyboardButton no = new InlineKeyboardButton();
        no.setText("Отмена");
        no.setCallbackData(CALLBACK_NO);
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        markup.setKeyboard(List.of(List.of(yes, no)));
        return markup;
    }

    private boolean startsWithCommand(String text, String command) {
        if (Objects.isNull(text) || !text.regionMatches(true, 0, command, 0, command.length())) {
            return false;
        }
        if (text.length() == command.length()) {
            return true;
        }
        char next = text.charAt(command.length());
        return Character.isWhitespace(next) || next == '@';
    }
}
