package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatSettings;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChatSettingsRepo;
import ru.zhendozzz.tgbot.messageStatBot.rest.ChatSettingsController.ChatSettingView;
import ru.zhendozzz.tgbot.messageStatBot.service.ChatActionService;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.SummaryService;
import ru.zhendozzz.tgbot.messageStatBot.service.WordsFilterService;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatSettingsControllerTest {

    private final ChatSettingsRepo chatSettingsRepo = mock(ChatSettingsRepo.class);
    private final SummaryService summaryService = mock(SummaryService.class);
    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final ChatActionService chatActionService = mock(ChatActionService.class);
    private final WordsFilterService wordsFilterService = mock(WordsFilterService.class);
    private final ChatSettingsController controller =
            new ChatSettingsController(chatSettingsRepo, summaryService, currentUserService,
                    messageExecutor, chatActionService, wordsFilterService);

    @Test
    @SuppressWarnings("unchecked")
    void hidesInternalSettingsAndShowsSummaryToggle() {
        when(chatSettingsRepo.findFirstByChatIdAndSettingName(anyString(), anyString())).thenReturn(null);
        when(currentUserService.isSuperAdmin(any())).thenReturn(false);
        when(chatActionService.findAll(anyString())).thenReturn(List.of());
        ExtendedModelMap model = new ExtendedModelMap();

        controller.getChatSettings("-100", null, null, new MockHttpServletRequest(), model);

        List<ChatSettingView> settings = (List<ChatSettingView>) model.get("settings");
        assertThat(settings).extracting(ChatSettingView::getName)
                .doesNotContain("chat_unavailable")
                .contains("enable_summary");
        ChatSettingView summary = settings.stream()
                .filter(setting -> "enable_summary".equals(setting.getName()))
                .findFirst()
                .orElseThrow();
        assertThat(summary.getLabel()).isEqualTo("Саммари за день");
        assertThat(model.get("superAdmin")).isEqualTo(false);
    }

    @Test
    void updateNeverWritesInternalFlag() throws Exception {
        when(chatSettingsRepo.findFirstByChatIdAndSettingName(anyString(), anyString())).thenReturn(null);

        controller.updateChatSettings("-100", List.of("enable_summary"), new MockHttpServletResponse());

        ArgumentCaptor<ChatSettings> saved = ArgumentCaptor.forClass(ChatSettings.class);
        verify(chatSettingsRepo, atLeastOnce()).save(saved.capture());
        assertThat(saved.getAllValues())
                .extracting(ChatSettings::getSettingName)
                .doesNotContain("chat_unavailable");
    }

    @Test
    void addsAndDeletesChatActions() {
        controller.addAction("-100", "погладить", "погладил", new RedirectAttributesModelMap());
        controller.deleteAction("-100", 7L);

        verify(chatActionService).add("-100", "погладить", "погладил");
        verify(chatActionService).delete("-100", 7L);
    }

    @Test
    void addsAndDeletesFilterWords() {
        controller.addWord("-100", "мат", new RedirectAttributesModelMap());
        controller.deleteWord("-100", 7L);

        verify(wordsFilterService).addWord("-100", "мат");
        verify(wordsFilterService).deleteWord("-100", 7L);
    }

    @Test
    void leaveChatSendsCommentAndLeavesForSuperAdmin() throws Exception {
        when(currentUserService.isSuperAdmin(any())).thenReturn(true);
        when(messageExecutor.sendMessage("-100", "До свидания")).thenReturn(1);
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.leaveChat("-100", "До свидания", new MockHttpServletRequest(), response);

        verify(messageExecutor).sendMessage("-100", "До свидания");
        verify(messageExecutor).leaveChat(-100L);
        assertThat(response.getRedirectedUrl()).isEqualTo("/app/chats");
    }

    @Test
    void leaveChatIsForbiddenForNonSuperAdmin() throws Exception {
        when(currentUserService.isSuperAdmin(any())).thenReturn(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.leaveChat("-100", "До свидания", new MockHttpServletRequest(), response);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(messageExecutor, never()).sendMessage(anyString(), anyString());
        verify(messageExecutor, never()).leaveChat(any());
    }
}
