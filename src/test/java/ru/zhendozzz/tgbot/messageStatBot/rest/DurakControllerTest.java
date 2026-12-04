package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakPlayer;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakRoom;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakScoreService;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakService;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.SettingsService;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DurakControllerTest {

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final DurakService durakService = mock(DurakService.class);
    private final DurakScoreService scoreService = mock(DurakScoreService.class);
    private final LogRepo logRepo = mock(LogRepo.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final DurakController controller = new DurakController(
            currentUserService, durakService, scoreService, logRepo, messageExecutor, settingsService);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "botUsername", "@test_bot");
        when(settingsService.isEnabled(anyString(), any(ChatSettingConstants.class))).thenReturn(true);
    }

    @Test
    void inviteRejectsUserWhoIsNotInChat() {
        DurakRoom room = room();
        when(currentUserService.idAsString(request)).thenReturn("u1");
        when(durakService.find("R1")).thenReturn(room);
        when(logRepo.findChatNameByChatId("-100")).thenReturn("Тестовый чат");
        when(messageExecutor.getUserStatusInChat("-100", "u1")).thenReturn("left");

        Map<String, Object> result = controller.invite("R1", "-100", request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(result).containsKey("error");
    }

    @Test
    void inviteRejectsChatWithoutGamesSetting() {
        DurakRoom room = room();
        when(currentUserService.idAsString(request)).thenReturn("u1");
        when(durakService.find("R1")).thenReturn(room);
        when(logRepo.findChatNameByChatId("-100")).thenReturn("Тестовый чат");
        when(settingsService.isEnabled("-100", ChatSettingConstants.ENABLE_DURAK_INVITES))
                .thenReturn(false);

        Map<String, Object> result = controller.invite("R1", "-100", request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(result.get("error").toString()).contains("отключены");
        verify(messageExecutor, never()).sendMessage(any(SendMessage.class));
    }

    @Test
    void inviteSendsMessageWithStartAppButton() {
        DurakRoom room = room();
        when(currentUserService.idAsString(request)).thenReturn("u1");
        when(durakService.find("R1")).thenReturn(room);
        when(logRepo.findChatNameByChatId("-100")).thenReturn("Тестовый чат");
        when(messageExecutor.getUserStatusInChat("-100", "u1")).thenReturn("member");
        when(messageExecutor.sendMessage(any(SendMessage.class))).thenReturn(10);

        Map<String, Object> result = controller.invite("R1", "-100", request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(result).containsEntry("ok", true);
        ArgumentCaptor<SendMessage> captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(captor.capture());
        SendMessage message = captor.getValue();
        assertThat(message.getChatId()).isEqualTo("-100");
        assertThat(message.getText()).contains("приглашает в дурака");
        assertThat(message.getReplyMarkup()).isNotNull();
        InlineKeyboardMarkup markup = (InlineKeyboardMarkup) message.getReplyMarkup();
        assertThat(markup.getKeyboard().get(0).get(0).getUrl())
                .isEqualTo("https://t.me/test_bot?startapp=durak_R1");
        assertThat(room.resultChatId).isEqualTo("-100");
        assertThat(room.invites).hasSize(1);
        assertThat(room.invites.get(0).messageId).isEqualTo(10);
    }

    @Test
    void topRequiresTelegramUser() {
        when(currentUserService.idAsString(request)).thenReturn(null);

        assertThat(controller.top(request)).isEmpty();
    }

    @Test
    void topReturnsScoresForAuthorizedUser() {
        when(currentUserService.idAsString(request)).thenReturn("u1");
        when(scoreService.top()).thenReturn(List.of(Map.of("place", 1, "name", "Иван")));

        assertThat(controller.top(request)).hasSize(1);
        verify(scoreService).top();
    }

    private DurakRoom room() {
        DurakRoom room = new DurakRoom("R1", "Стол", "u1", 2);
        room.players.add(new DurakPlayer("u1", "Иван"));
        return room;
    }
}
