package ru.zhendozzz.tgbot.messageStatBot.rest;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.zhendozzz.tgbot.messageStatBot.config.AdminAuthGuard;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatOptionDto;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakPlayer;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakRoom;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakScoreService;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakService;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.SettingsService;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Страница дурака. Сама игра идёт по WebSocket {@code /ws/durak}; здесь — проверка
 * Telegram-пользователя, топ очков и приглашение в чат через бота.
 */
@Controller
@RequestMapping("/app/durak")
@Slf4j
public class DurakController {

    private static final List<String> CHAT_MEMBER_STATUSES = List.of("member", "administrator", "creator");

    private final CurrentUserService currentUserService;
    private final DurakService durakService;
    private final DurakScoreService scoreService;
    private final LogRepo logRepo;
    private final MessageExecutor messageExecutor;
    private final SettingsService settingsService;

    @Value("${telegram.bot.username}")
    private String botUsername;

    public DurakController(
            CurrentUserService currentUserService,
            DurakService durakService,
            DurakScoreService scoreService,
            LogRepo logRepo,
            MessageExecutor messageExecutor,
            SettingsService settingsService
    ) {
        this.currentUserService = currentUserService;
        this.durakService = durakService;
        this.scoreService = scoreService;
        this.logRepo = logRepo;
        this.messageExecutor = messageExecutor;
        this.settingsService = settingsService;
    }

    @GetMapping
    public String durak(HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        String userId = currentUserService.idAsString(request);
        if (Objects.isNull(userId)) {
            AdminAuthGuard.writeBootstrap(response);
            return null;
        }
        model.addAttribute("botUsername", botName());
        model.addAttribute("chats", groupChats());
        return "durak";
    }

    /** Топ игроков по очкам для панели в лобби. */
    @GetMapping("/top")
    @ResponseBody
    public List<Map<String, Object>> top(HttpServletRequest request) {
        if (Objects.isNull(currentUserService.idAsString(request))) {
            return List.of();
        }
        try {
            return scoreService.top();
        } catch (Exception e) {
            log.warn("durak: не удалось загрузить топ: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * Приглашение в конкретный чат: сообщение отправляет бот, а не пользователь.
     * Отправлять можно только в чат, где бот присутствует и сам игрок состоит.
     */
    @PostMapping("/invite")
    @ResponseBody
    public Map<String, Object> invite(
            @RequestParam("roomId") String roomId,
            @RequestParam("chatId") String chatId,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        String userId = currentUserService.idAsString(request);
        if (Objects.isNull(userId)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return Map.of("error", "Нужен вход через Telegram");
        }
        DurakRoom room = durakService.find(roomId);
        if (Objects.isNull(room) || room.status != DurakRoom.Status.WAITING) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return Map.of("error", "Комната не найдена или игра уже началась");
        }
        DurakPlayer player = room.player(userId);
        if (Objects.isNull(player)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return Map.of("error", "Вы не за этим столом");
        }
        String chatName = logRepo.findChatNameByChatId(chatId);
        if (Objects.isNull(chatName) || !chatId.startsWith("-")) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return Map.of("error", "Чат не найден");
        }
        if (!settingsService.isEnabled(chatId, ChatSettingConstants.ENABLE_DURAK_INVITES)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return Map.of("error", "В этом чате приглашения в игры отключены");
        }
        String status;
        try {
            status = messageExecutor.getUserStatusInChat(chatId, userId);
        } catch (Exception e) {
            log.warn("durak: не удалось проверить участие в чате {}: {}", chatId, e.getMessage());
            response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
            return Map.of("error", "Не удалось проверить чат");
        }
        if (Objects.isNull(status) || !CHAT_MEMBER_STATUSES.contains(status)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return Map.of("error", "Вы не состоите в этом чате");
        }
        synchronized (room) {
            if (room.invitedChats.contains(chatId)) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                return Map.of("error", "В этот чат уже отправляли приглашение");
            }
        }

        String link = "https://t.me/" + botName() + "?startapp=durak_" + room.id;
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText("🎴 " + player.name + " приглашает в дурака.\n"
                + "Стол: " + room.name + " (" + room.players.size() + "/" + room.maxPlayers + ").\n"
                + "Присоединяйтесь!");
        InlineKeyboardButton button = new InlineKeyboardButton();
        button.setText("Открыть стол");
        button.setUrl(link);
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        markup.setKeyboard(List.of(List.of(button)));
        message.setReplyMarkup(markup);

        Integer messageId;
        try {
            messageId = messageExecutor.sendMessage(message);
        } catch (Exception e) {
            log.warn("durak: не удалось отправить приглашение в {}: {}", chatId, e.getMessage());
            response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
            return Map.of("error", "Не удалось отправить сообщение в чат");
        }
        if (Objects.isNull(messageId)) {
            response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
            return Map.of("error", "Не удалось отправить сообщение в чат");
        }
        synchronized (room) {
            if (room.status != DurakRoom.Status.WAITING) {
                try {
                    messageExecutor.deleteMessage(Long.valueOf(chatId), messageId);
                } catch (Exception e) {
                    log.warn("durak: не удалось удалить позднее приглашение {}: {}", messageId, e.getMessage());
                }
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return Map.of("error", "Игра уже началась");
            }
            room.invitedChats.add(chatId);
            room.invites.add(new DurakRoom.Invite(chatId, messageId));
            if (Objects.isNull(room.resultChatId)) {
                room.resultChatId = chatId;
            }
        }
        return Map.of("ok", true, "chatName", chatName);
    }

    private String botName() {
        return Objects.toString(botUsername, "").replace("@", "");
    }

    private List<ChatOptionDto> groupChats() {
        try {
            return logRepo.findGroupChats().stream()
                    .filter(chat -> settingsService.isEnabled(
                            chat.getChatId(), ChatSettingConstants.ENABLE_DURAK_INVITES))
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("durak: не удалось загрузить список чатов: {}", e.getMessage());
            return List.of();
        }
    }
}
