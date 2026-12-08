package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import ru.zhendozzz.tgbot.messageStatBot.dto.StatsViewDto;
import ru.zhendozzz.tgbot.messageStatBot.entity.Marriage;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StatsServiceTest {

    private final LogRepo logRepo = mock(LogRepo.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final MarriageService marriageService = mock(MarriageService.class);
    private final StatsService statsService =
            new StatsService(logRepo, messageExecutor, settingsService, marriageService);

    @Test
    void topShowsLongestMarriagesEvenWithoutTalkers() {
        when(logRepo.findByChatIdAndDateBetweenOrderByCountDesc(anyString(), any(), any()))
                .thenReturn(List.of());
        Marriage marriage = new Marriage();
        when(marriageService.topLongest("-100")).thenReturn(List.of(marriage));
        when(marriageService.coupleNames(marriage)).thenReturn("Иван и Пётр");
        when(marriageService.durationText(marriage)).thenReturn("5 дней");

        statsService.sendChatty(-100L);

        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(sent.capture());
        assertThat(sent.getValue().getText())
                .contains("Топ 3 самых длительных брака:")
                .contains("Иван и Пётр — 5 дней");
    }

    @Test
    void topWithoutMarriagesDoesNotShowMarriageSection() {
        StatsViewDto talker = mock(StatsViewDto.class);
        when(talker.getUserId()).thenReturn("1");
        when(talker.getCount()).thenReturn(5);
        when(logRepo.findByChatIdAndDateBetweenOrderByCountDesc(anyString(), any(), any()))
                .thenReturn(List.of(talker));
        when(logRepo.findUserNameByUserId("1")).thenReturn(List.of("Иван"));
        when(marriageService.topLongest("-100")).thenReturn(List.of());

        statsService.sendChatty(-100L);

        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(sent.capture());
        assertThat(sent.getValue().getText())
                .contains("Топ 10 болтунов")
                .doesNotContain("брак");
    }

    @Test
    void emptyTopAndNoMarriagesKeepsOldMessage() {
        when(logRepo.findByChatIdAndDateBetweenOrderByCountDesc(anyString(), any(), any()))
                .thenReturn(List.of());
        when(marriageService.topLongest("-100")).thenReturn(List.of());

        statsService.sendChatty(-100L);

        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(sent.capture());
        assertThat(sent.getValue().getText())
                .contains("молчат все")
                .doesNotContain("брак");
    }
}
