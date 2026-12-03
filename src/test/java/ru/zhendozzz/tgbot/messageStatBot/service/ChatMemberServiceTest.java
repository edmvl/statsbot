package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatMember;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChatMemberRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ChatMemberServiceTest {

    private static final String CHAT = "-100";
    private static final String USER = "42";

    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final ChatMemberRepo chatMemberRepo = mock(ChatMemberRepo.class);
    private final LogRepo logRepo = mock(LogRepo.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final ChatMemberService service = new ChatMemberService(
            messageExecutor, chatMemberRepo, logRepo, settingsService);

    @Test
    void commandDoesNotRefreshActivity() {
        when(settingsService.isEnabled(Long.valueOf(CHAT), ChatSettingConstants.ENABLE_MEMBER_CONTROL))
                .thenReturn(true);

        service.processMessage(message(".топ"), null);

        verifyNoInteractions(chatMemberRepo);
    }

    @Test
    void horoscopeCommandDoesNotRefreshActivity() {
        when(settingsService.isEnabled(Long.valueOf(CHAT), ChatSettingConstants.ENABLE_MEMBER_CONTROL))
                .thenReturn(true);

        service.processMessage(message("Овен"), null);

        verifyNoInteractions(chatMemberRepo);
    }

    @Test
    void realMessageRefreshesActivity() {
        when(settingsService.isEnabled(Long.valueOf(CHAT), ChatSettingConstants.ENABLE_MEMBER_CONTROL))
                .thenReturn(true);
        when(chatMemberRepo.findByUserIdAndChatId(USER, CHAT)).thenReturn(List.of());

        service.processMessage(message("привет, соседи"), null);

        verify(chatMemberRepo).save(any(ChatMember.class));
    }

    @Test
    void messageWithoutTextStillCountsAsActivity() {
        when(settingsService.isEnabled(Long.valueOf(CHAT), ChatSettingConstants.ENABLE_MEMBER_CONTROL))
                .thenReturn(true);
        when(chatMemberRepo.findByUserIdAndChatId(USER, CHAT)).thenReturn(List.of());

        service.processMessage(message(""), null);

        verify(chatMemberRepo).save(any(ChatMember.class));
    }

    private MessageDTO message(String text) {
        return MessageDTO.builder()
                .chatId(Long.valueOf(CHAT))
                .userId(Long.valueOf(USER))
                .userText(text)
                .build();
    }
}
