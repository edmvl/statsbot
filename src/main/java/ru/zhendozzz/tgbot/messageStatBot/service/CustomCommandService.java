package ru.zhendozzz.tgbot.messageStatBot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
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
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Кастомные команды: пользователь платит 10 звёзд, задаёт имя и текст ответа.
 * После оплаты команда доступна только оплатившему пользователю.
 */
@Slf4j
@Service
public class CustomCommandService implements CommandExecutable, NeedProcessMessage {

    public static final String PAYLOAD_PREFIX = "cc:";
    public static final int PRICE = 10;

    private static final int MAX_RESPONSE_LENGTH = 1000;
    private static final Pattern NAME_PATTERN = Pattern.compile("[\\p{L}\\p{N}_-]{1,32}");

    private static final Set<String> RESERVED = Arrays.stream(BotCommands.values())
            .map(BotCommands::getCommand)
            .map(command -> command.replaceFirst("^[./]", ""))
            .map(command -> command.toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());

    private final CustomCommandRepo commandRepo;
    private final CustomCommandOrderRepo orderRepo;
    private final ChatActionService chatActionService;
    private final MessageExecutor messageExecutor;

    public CustomCommandService(CustomCommandRepo commandRepo,
                                CustomCommandOrderRepo orderRepo,
                                ChatActionService chatActionService,
                                MessageExecutor messageExecutor) {
        this.commandRepo = commandRepo;
        this.orderRepo = orderRepo;
        this.chatActionService = chatActionService;
        this.messageExecutor = messageExecutor;
    }

    // ------------------------------------------------------------------ команды

    @Override
    public void executeCommand(MessageDTO messageDTO, Update update) {
        if (Objects.isNull(messageDTO) || Objects.isNull(messageDTO.getChatId())
                || Objects.isNull(messageDTO.getUserText())) {
            return;
        }
        String text = messageDTO.getUserText().trim();
        if (startsWithCommand(text, BotCommands.ADD_CUSTOM_COMMAND.getCommand())) {
            startPurchase(messageDTO, text);
            return;
        }
        if (!text.startsWith(".")) {
            return;
        }
        String name = firstToken(text.substring(1));
        if (name.isEmpty()) {
            return;
        }
        commandRepo.findFirstByChatIdAndCommandNameIgnoreCase(String.valueOf(messageDTO.getChatId()), name)
                .filter(command -> Objects.equals(command.getCreatedBy(),
                        String.valueOf(messageDTO.getUserId())))
                .ifPresent(command -> messageExecutor.sendMessage(
                        messageDTO.getChatId(), command.getResponseText(), messageDTO.getMessageId()));
    }

    private void startPurchase(MessageDTO messageDTO, String text) {
        String prefix = BotCommands.ADD_CUSTOM_COMMAND.getCommand();
        String rest = text.substring(prefix.length()).trim();
        int space = firstWhitespace(rest);
        if (space < 0) {
            usage(messageDTO);
            return;
        }
        String rawName = rest.substring(0, space);
        String response = rest.substring(space).trim();
        try {
            String name = normalizeName(rawName);
            validateResponse(response);
            validateAvailable(String.valueOf(messageDTO.getChatId()), name);
            if (AccessConstants.SUPER_ADMIN_ID.equals(messageDTO.getUserId())) {
                createFreeCommand(messageDTO, name, response);
            } else {
                createOrderAndInvoice(messageDTO, name, response);
            }
        } catch (IllegalArgumentException e) {
            messageExecutor.sendMessage(messageDTO.getChatId(), e.getMessage(), messageDTO.getMessageId());
        } catch (Exception e) {
            log.error("Не удалось добавить кастомную команду: {}", e.getMessage());
            messageExecutor.sendMessage(messageDTO.getChatId(),
                    "Не удалось добавить команду. Попробуйте позже.", messageDTO.getMessageId());
        }
    }

    private void createFreeCommand(MessageDTO messageDTO, String name, String response) {
        String chatId = String.valueOf(messageDTO.getChatId());
        Optional<CustomCommandOrder> pending = orderRepo
                .findFirstByChatIdAndCommandNameIgnoreCaseAndStatusOrderByIdDesc(
                        chatId, name, CustomCommandOrder.STATUS_PENDING);
        if (pending.isPresent()) {
            messageExecutor.sendMessage(messageDTO.getChatId(),
                    "Команда ." + name + " уже ожидает оплаты.", messageDTO.getMessageId());
            return;
        }
        CustomCommand command = new CustomCommand();
        command.setChatId(chatId);
        command.setCommandName(name);
        command.setResponseText(response);
        command.setCreatedBy(String.valueOf(messageDTO.getUserId()));
        command.setCreatedAt(LocalDateTime.now());
        commandRepo.save(command);
        messageExecutor.sendMessage(messageDTO.getChatId(),
                "✅ Команда ." + name + " добавлена бесплатно (супер-админ).\n"
                        + "Вызвать можете только вы: ." + name,
                messageDTO.getMessageId());
    }

    private void createOrderAndInvoice(MessageDTO messageDTO, String name, String response) {
        String chatId = String.valueOf(messageDTO.getChatId());
        Optional<CustomCommandOrder> pending = orderRepo
                .findFirstByChatIdAndCommandNameIgnoreCaseAndStatusOrderByIdDesc(
                        chatId, name, CustomCommandOrder.STATUS_PENDING);
        if (pending.isPresent()) {
            messageExecutor.sendMessage(messageDTO.getChatId(),
                    "Команда ." + name + " уже ожидает оплаты.", messageDTO.getMessageId());
            return;
        }

        CustomCommandOrder order = new CustomCommandOrder();
        order.setChatId(chatId);
        order.setCreatorId(String.valueOf(messageDTO.getUserId()));
        order.setCommandName(name);
        order.setResponseText(response);
        order.setAmount(PRICE);
        order.setStatus(CustomCommandOrder.STATUS_PENDING);
        order.setCreatedAt(LocalDateTime.now());
        orderRepo.save(order);

        String link = messageExecutor.createInvoiceLink(
                "Кастомная команда",
                "Команда ." + name + " будет доступна только вам",
                PAYLOAD_PREFIX + order.getId(),
                PRICE);
        if (Objects.isNull(link)) {
            orderRepo.delete(order);
            messageExecutor.sendMessage(messageDTO.getChatId(),
                    "Не удалось создать счёт. Попробуйте позже.", messageDTO.getMessageId());
            return;
        }
        String text = "Кастомная команда ." + name + "\n"
                + "Цена: " + PRICE + " ⭐\n"
                + "После оплаты команда станет доступна только вам.\n\n"
                + "Оплатить: " + link;
        messageExecutor.sendMessage(messageDTO.getChatId(), text, messageDTO.getMessageId());
    }

    private void validateAvailable(String chatId, String name) {
        String chatKey = String.valueOf(chatId);
        if (RESERVED.stream().anyMatch(name::startsWith)) {
            throw new IllegalArgumentException("Это имя занято служебной командой бота.");
        }
        if (chatActionService.exists(chatKey, name)) {
            throw new IllegalArgumentException("Такое действие уже есть в настройках чата.");
        }
        if (commandRepo.existsByChatIdAndCommandNameIgnoreCase(chatKey, name)) {
            throw new IllegalArgumentException("Такая кастомная команда уже существует.");
        }
    }

    private String normalizeName(String rawName) {
        String value = Objects.toString(rawName, "").trim();
        while (value.startsWith(".") || value.startsWith("/")) {
            value = value.substring(1).trim();
        }
        value = value.toLowerCase(Locale.ROOT);
        if (value.isEmpty() || !NAME_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "Имя команды — до 32 букв, цифр, «_» или «-», без пробелов. "
                            + "Например: .добавитькоманду привет Привет!");
        }
        return value;
    }

    private void validateResponse(String response) {
        if (Objects.isNull(response) || response.isBlank()) {
            throw new IllegalArgumentException(
                    "Укажите текст ответа. Например: .добавитькоманду привет Привет!");
        }
        if (response.length() > MAX_RESPONSE_LENGTH) {
            throw new IllegalArgumentException("Текст ответа слишком длинный (до "
                    + MAX_RESPONSE_LENGTH + " символов).");
        }
    }

    private void usage(MessageDTO messageDTO) {
        messageExecutor.sendMessage(messageDTO.getChatId(),
                "Формат: .добавитькоманду имя текст\n"
                        + "Например: .добавитькоманду привет Привет, это моя команда!\n"
                        + "Цена: " + PRICE + " ⭐",
                messageDTO.getMessageId());
    }

    // ------------------------------------------------------------------ оплата

    @Override
    public void processMessage(MessageDTO messageDTO, Update update) {
        Message message = Objects.nonNull(update) ? update.getMessage() : null;
        if (Objects.isNull(message) || !message.hasSuccessfulPayment()) {
            return;
        }
        SuccessfulPayment payment = message.getSuccessfulPayment();
        if (Objects.isNull(payment) || !isCustomPayload(payment.getInvoicePayload())) {
            return;
        }
        Optional<CustomCommandOrder> found = orderFromPayload(payment.getInvoicePayload());
        if (found.isEmpty()) {
            log.warn("Кастомная команда: оплата по неизвестному счёту {}", payment.getInvoicePayload());
            return;
        }
        CustomCommandOrder order = found.get();
        if (CustomCommandOrder.STATUS_PAID.equals(order.getStatus())) {
            return;
        }
        if (!Integer.valueOf(PRICE).equals(payment.getTotalAmount())) {
            log.warn("Кастомная команда: неверная сумма {} по счёту {}",
                    payment.getTotalAmount(), order.getId());
            return;
        }

        CustomCommand command = new CustomCommand();
        command.setChatId(order.getChatId());
        command.setCommandName(order.getCommandName());
        command.setResponseText(order.getResponseText());
        command.setCreatedBy(Objects.nonNull(messageDTO.getUserId())
                ? String.valueOf(messageDTO.getUserId())
                : order.getCreatorId());
        command.setCreatedAt(LocalDateTime.now());
        try {
            commandRepo.save(command);
        } catch (DataIntegrityViolationException e) {
            log.warn("Кастомная команда .{} уже существует, оплата по счёту {}",
                    order.getCommandName(), order.getId());
            markPaid(order, payment);
            messageExecutor.sendMessage(order.getChatId(),
                    "Команда ." + order.getCommandName() + " уже существует. Напишите администратору.");
            return;
        }

        markPaid(order, payment);
        messageExecutor.sendMessage(order.getChatId(),
                "✅ Команда ." + order.getCommandName() + " добавлена.\n"
                        + "Теперь её можете вызвать только вы.");
    }

    private void markPaid(CustomCommandOrder order, SuccessfulPayment payment) {
        order.setStatus(CustomCommandOrder.STATUS_PAID);
        order.setChargeId(payment.getTelegramPaymentChargeId());
        order.setPaidAt(LocalDateTime.now());
        orderRepo.save(order);
    }

    /** Нужен DefaultProcessor: по префиксу решает, кто отвечает на pre_checkout_query. */
    public boolean isCustomPayload(String payload) {
        return Objects.nonNull(payload) && payload.startsWith(PAYLOAD_PREFIX);
    }

    public void confirmPreCheckout(PreCheckoutQuery query) {
        if (Objects.isNull(query)) {
            return;
        }
        boolean ok = false;
        Optional<CustomCommandOrder> order = orderFromPayload(query.getInvoicePayload());
        ok = order.isPresent()
                && CustomCommandOrder.STATUS_PENDING.equals(order.get().getStatus())
                && Integer.valueOf(PRICE).equals(query.getTotalAmount())
                && "XTR".equals(query.getCurrency());
        messageExecutor.answerPreCheckoutQuery(query.getId(), ok,
                ok ? null : "Счёт не актуален");
    }

    private Optional<CustomCommandOrder> orderFromPayload(String payload) {
        if (!isCustomPayload(payload)) {
            return Optional.empty();
        }
        try {
            return orderRepo.findById(Long.valueOf(payload.substring(PAYLOAD_PREFIX.length())));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Только команды, оплаченные этим пользователем: они персональные. */
    public List<CustomCommand> findAll(String chatId, String userId) {
        if (Objects.isNull(chatId) || chatId.isBlank()
                || Objects.isNull(userId) || userId.isBlank()) {
            return List.of();
        }
        return commandRepo.findByChatIdAndCreatedByOrderByCommandNameAsc(chatId, userId);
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

    private int firstWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private String firstToken(String text) {
        int space = firstWhitespace(text);
        String token = space < 0 ? text : text.substring(0, space);
        return token.trim().toLowerCase(Locale.ROOT);
    }
}
