package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.Marriage;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.MarriageRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.UserRepo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarriageServiceTest {

    private final MarriageRepo marriageRepo = mock(MarriageRepo.class);
    private final UserRepo userRepo = mock(UserRepo.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final MarriageCertificateService certificateService = mock(MarriageCertificateService.class);
    private final MarriageService service = new MarriageService(
            marriageRepo, userRepo, messageExecutor, settingsService, certificateService);

    @Test
    void adminMarriesTwoMentionedUsersAndSendsCertificate() throws Exception {
        when(settingsService.isUserAdmin(-100L, 1L)).thenReturn(true);
        when(marriageRepo.findActiveByUser(anyString(), anyString())).thenReturn(List.of());
        when(certificateService.render(any(), anyString())).thenReturn(new byte[]{1, 2, 3});
        when(messageExecutor.sendMediaFiles(eq("-100"), anyString(), any())).thenReturn("1");

        Message command = mock(Message.class);
        MessageEntity first = textMention(2L, "Иван", "Петров", "ivan");
        MessageEntity second = textMention(3L, "Пётр", "Сидоров", "petr");
        when(command.getEntities()).thenReturn(List.of(first, second));
        Update update = mock(Update.class);
        when(update.getMessage()).thenReturn(command);

        service.executeCommand(dto(".брак @ivan @petr", 1L), update);

        ArgumentCaptor<Marriage> saved = ArgumentCaptor.forClass(Marriage.class);
        verify(marriageRepo).save(saved.capture());
        Marriage marriage = saved.getValue();
        assertThat(marriage.getChatId()).isEqualTo("-100");
        assertThat(marriage.getUser1Id()).isEqualTo("2");
        assertThat(marriage.getUser2Id()).isEqualTo("3");
        assertThat(marriage.getUser1Name()).isEqualTo("Иван Петров");
        assertThat(marriage.getUser2Name()).isEqualTo("Пётр Сидоров");
        assertThat(marriage.getMarriedAt()).isNotNull();
        verify(messageExecutor).sendMediaFiles(eq("-100"), contains("Иван Петров"), any());
    }

    @Test
    void onlyAdminCanMarry() {
        when(settingsService.isUserAdmin(-100L, 1L)).thenReturn(false);

        service.executeCommand(dto(".брак @ivan @petr", 1L), mock(Update.class));

        verify(marriageRepo, never()).save(any());
        verify(messageExecutor).sendMessage(eq(-100L), contains("только администратор"), eq(10));
    }

    @Test
    void spouseCanDivorceOwnMarriage() {
        Marriage marriage = activeMarriage();
        when(marriageRepo.findActiveByUser("-100", "1")).thenReturn(List.of(marriage));

        service.executeCommand(dto(".развод", 1L), mock(Update.class));

        verify(marriageRepo).save(marriage);
        assertThat(marriage.getDivorcedAt()).isNotNull();
        verify(messageExecutor).sendMessage(eq(-100L), contains("Брак расторгнут"), eq(10));
    }

    @Test
    void adminCanDivorcePairByMentions() {
        when(settingsService.isUserAdmin(-100L, 1L)).thenReturn(true);
        Marriage marriage = activeMarriage();
        when(marriageRepo.findActiveByUser("-100", "1")).thenReturn(List.of());
        when(marriageRepo.findActivePair("-100", "2", "3")).thenReturn(Optional.of(marriage));

        Message command = mock(Message.class);
        MessageEntity first = textMention(2L, "Иван", "Петров", "ivan");
        MessageEntity second = textMention(3L, "Пётр", "Сидоров", "petr");
        when(command.getEntities()).thenReturn(List.of(first, second));
        Update update = mock(Update.class);
        when(update.getMessage()).thenReturn(command);

        service.executeCommand(dto(".развод @ivan @petr", 1L), update);

        verify(marriageRepo).save(marriage);
        assertThat(marriage.getDivorcedAt()).isNotNull();
    }

    @Test
    void topLongestAsksRepo() {
        List<Marriage> marriages = List.of(activeMarriage());
        when(marriageRepo.findTop3ByChatIdAndDivorcedAtIsNullOrderByMarriedAtAsc("-100"))
                .thenReturn(marriages);

        assertThat(service.topLongest("-100")).isSameAs(marriages);
    }

    private MessageEntity textMention(Long id, String firstName, String lastName, String userName) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getFirstName()).thenReturn(firstName);
        when(user.getLastName()).thenReturn(lastName);
        when(user.getUserName()).thenReturn(userName);
        when(user.getIsBot()).thenReturn(false);
        when(userRepo.findById(String.valueOf(id))).thenReturn(Optional.empty());
        MessageEntity entity = mock(MessageEntity.class);
        when(entity.getType()).thenReturn("text_mention");
        when(entity.getUser()).thenReturn(user);
        return entity;
    }

    private Marriage activeMarriage() {
        Marriage marriage = new Marriage();
        marriage.setId(7L);
        marriage.setChatId("-100");
        marriage.setUser1Id("1");
        marriage.setUser1Name("Иван Петров");
        marriage.setUser1Username("ivan");
        marriage.setUser2Id("2");
        marriage.setUser2Name("Пётр Сидоров");
        marriage.setUser2Username("petr");
        marriage.setMarriedAt(LocalDateTime.now().minusDays(5));
        return marriage;
    }

    private MessageDTO dto(String text, Long userId) {
        return MessageDTO.builder()
                .chatId(-100L)
                .chatName("Тестовый чат")
                .messageId(10)
                .userId(userId)
                .userText(text)
                .build();
    }
}
