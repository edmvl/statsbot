package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatSettings;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChatSettingsRepo;
import ru.zhendozzz.tgbot.messageStatBot.service.ChatActionService;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.SummaryService;
import ru.zhendozzz.tgbot.messageStatBot.service.WordsFilterService;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Controller
@RequestMapping("/app/chat-settings")
public class ChatSettingsController {

    private final ChatSettingsRepo chatSettingsRepo;
    private final SummaryService summaryService;
    private final CurrentUserService currentUserService;
    private final MessageExecutor messageExecutor;
    private final ChatActionService chatActionService;
    private final WordsFilterService wordsFilterService;

    public ChatSettingsController(ChatSettingsRepo chatSettingsRepo,
                                  SummaryService summaryService,
                                  CurrentUserService currentUserService,
                                  MessageExecutor messageExecutor,
                                  ChatActionService chatActionService,
                                  WordsFilterService wordsFilterService) {
        this.chatSettingsRepo = chatSettingsRepo;
        this.summaryService = summaryService;
        this.currentUserService = currentUserService;
        this.messageExecutor = messageExecutor;
        this.chatActionService = chatActionService;
        this.wordsFilterService = wordsFilterService;
    }

    @GetMapping("/{chatId}")
    public String getChatSettings(@PathVariable String chatId,
                                  @RequestParam(value = "summary", required = false) String summary,
                                  @RequestParam(value = "leaveError", required = false) String leaveError,
                                  HttpServletRequest request,
                                  Model model) {
        List<ChatSettingView> settings = new ArrayList<>();
        for (ChatSettingConstants constant : ChatSettingConstants.values()) {
            if (constant.isInternal()) {
                // Служебные флаги (например, chat_unavailable) в интерфейсе не показываем.
                continue;
            }
            ChatSettings setting = chatSettingsRepo.findFirstByChatIdAndSettingName(chatId, constant.getDbValue());
            boolean enabled = Objects.nonNull(setting)
                    ? "true".equals(setting.getSettingValue())
                    : constant == ChatSettingConstants.ENABLE_WORD_FILTER;
            settings.add(new ChatSettingView(constant.getDbValue(), enabled));
        }
        model.addAttribute("chatId", chatId);
        model.addAttribute("settings", settings);
        model.addAttribute("filterWords", wordsFilterService.findAll(chatId));
        model.addAttribute("actions", chatActionService.findAll(chatId));
        model.addAttribute("superAdmin", currentUserService.isSuperAdmin(request));
        model.addAttribute("lastSummaryDate", summaryService.lastSummaryDate(chatId));
        model.addAttribute("summaryResult", summary);
        model.addAttribute("leaveError", leaveError);
        return "chat-settings";
    }

    @PostMapping("/{chatId}")
    public String updateChatSettings(
            @PathVariable String chatId,
            @RequestParam(value = "setting", required = false) List<String> enabledSettings,
            HttpServletResponse response
    ) throws IOException {
        List<String> enabled = Objects.nonNull(enabledSettings) ? enabledSettings : new ArrayList<>();

        for (ChatSettingConstants constant : ChatSettingConstants.values()) {
            if (constant.isInternal()) {
                // Служебные флаги из формы не принимаем: значение меняет только сам бот.
                continue;
            }
            String settingName = constant.getDbValue();
            boolean shouldBeEnabled = enabled.contains(settingName);

            ChatSettings existing = chatSettingsRepo.findFirstByChatIdAndSettingName(chatId, settingName);
            if (Objects.isNull(existing)) {
                ChatSettings newSetting = new ChatSettings();
                newSetting.setChatId(chatId);
                newSetting.setSettingName(settingName);
                newSetting.setSettingValue(String.valueOf(shouldBeEnabled));
                chatSettingsRepo.save(newSetting);
            } else {
                existing.setSettingValue(String.valueOf(shouldBeEnabled));
                chatSettingsRepo.save(existing);
            }
        }

        response.sendRedirect("/app/chat-settings/" + chatId);
        return "chat-settings";
    }

    /** Добавить действие чата: .погладить → «Иван погладил Петра». */
    @PostMapping("/{chatId}/actions")
    public String addAction(@PathVariable String chatId,
                            @RequestParam(value = "actionName", required = false) String actionName,
                            @RequestParam(value = "pastForm", required = false) String pastForm,
                            RedirectAttributes redirectAttributes) {
        try {
            chatActionService.add(chatId, actionName, pastForm);
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("actionError", e.getMessage());
        }
        return "redirect:/app/chat-settings/" + chatId;
    }

    @PostMapping("/{chatId}/actions/{actionId}/delete")
    public String deleteAction(@PathVariable String chatId,
                               @PathVariable Long actionId) {
        chatActionService.delete(chatId, actionId);
        return "redirect:/app/chat-settings/" + chatId;
    }

    @PostMapping("/{chatId}/words")
    public String addWord(@PathVariable String chatId,
                          @RequestParam(value = "word", required = false) String word,
                          RedirectAttributes redirectAttributes) {
        try {
            wordsFilterService.addWord(chatId, word);
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("wordError", e.getMessage());
        }
        return "redirect:/app/chat-settings/" + chatId;
    }

    @PostMapping("/{chatId}/words/{wordId}/delete")
    public String deleteWord(@PathVariable String chatId,
                             @PathVariable Long wordId) {
        wordsFilterService.deleteWord(chatId, wordId);
        return "redirect:/app/chat-settings/" + chatId;
    }

    /**
     * Вывести бота из чата. Доступно только супер-админу.
     * Сначала отправляем комментарий в чат, затем LeaveChat.
     */
    @PostMapping("/{chatId}/leave")
    public void leaveChat(@PathVariable String chatId,
                          @RequestParam(value = "comment", required = false) String comment,
                          HttpServletRequest request,
                          HttpServletResponse response) throws IOException {
        if (!currentUserService.isSuperAdmin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
            return;
        }
        String text = Objects.toString(comment, "").trim();
        if (text.isEmpty()) {
            text = "Бот покидает чат по решению администратора.";
        }
        if (text.length() > 1000) {
            text = text.substring(0, 1000);
        }
        try {
            Integer messageId = messageExecutor.sendMessage(chatId, text);
            if (Objects.isNull(messageId)) {
                response.sendRedirect("/app/chat-settings/" + chatId + "?leaveError=1");
                return;
            }
            messageExecutor.leaveChat(Long.valueOf(chatId));
            response.sendRedirect("/app/chats");
        } catch (Exception e) {
            response.sendRedirect("/app/chat-settings/" + chatId + "?leaveError=1");
        }
    }

    /**
     * DTO для отображения настройки в шаблоне.
     */
    public static class ChatSettingView {
        private final String name;
        private final boolean enabled;

        public ChatSettingView(String name, boolean enabled) {
            this.name = name;
            this.enabled = enabled;
        }

        public String getName() {
            return name;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public String getLabel() {
            switch (name) {
                case "enable_selected": return "Спонсор дня";
                case "enable_holidays": return "Праздники";
                case "enable_stats": return "Статистика";
                case "enable_reminder": return "Напоминания о сезонах";
                case "trip_channel": return "Канал поездок";
                case "enable_member_control": return "Контроль участников";
                case "enable_ads": return "Показывать объявления";
                case "enable_bot_mention_filter": return "Запрет ботов";
                case "enable_word_filter": return "Фильтр слов";
                case "enable_summary": return "Саммари за день";
                case "enable_ad_filter": return "Фильтр рекламных сообщений";
                case "enable_voice": return "Распознавание голосовых";
                case "enable_durak_invites": return "Приглашения в игры";
                default: return name;
            }
        }
    }
}
