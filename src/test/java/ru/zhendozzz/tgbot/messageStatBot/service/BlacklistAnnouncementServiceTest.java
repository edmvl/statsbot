package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import ru.zhendozzz.tgbot.messageStatBot.entity.FeedBack;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.FeedBackRepo;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BlacklistAnnouncementServiceTest {

    private final SettingsService settingsService = mock(SettingsService.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final FeedBackRepo feedBackRepo = mock(FeedBackRepo.class);
    private final BlacklistAnnouncementService service =
            new BlacklistAnnouncementService(settingsService, messageExecutor, feedBackRepo);

    @Test
    void announcesAddedDataToTripChat() {
        FeedBack feedback = new FeedBack();
        feedback.setId(7L);
        feedback.setTargetUserId("777");
        feedback.setTargetUserName("Иван Петров");
        feedback.setPhone("+7 912 345-67-89");
        feedback.setCarNumber("А123ВС 116");
        when(settingsService.findTripChannelId()).thenReturn("-100");
        when(feedBackRepo.findById(7L)).thenReturn(Optional.of(feedback));

        service.announce(7L);

        verify(messageExecutor).sendMessage(eq("-100"),
                contains("доску позора"));
        verify(messageExecutor).sendMessage(eq("-100"),
                contains("Проверить можно, отправив номер"));
    }

    @Test
    void skipsWithoutTripChat() {
        when(settingsService.findTripChannelId()).thenReturn(null);

        service.announce(7L);

        verify(messageExecutor, never()).sendMessage(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void buildTextIncludesContacts() {
        FeedBack feedback = new FeedBack();
        feedback.setId(7L);
        feedback.setTargetUserId("777");
        feedback.setTargetUserName("Иван Петров");
        feedback.setPhone("+7 912 345-67-89");
        feedback.setCarNumber("А123ВС 116");

        String text = service.buildText(feedback);

        assertThat(text)
                .contains("Иван Петров")
                .contains("+7 912 345-67-89")
                .contains("А123ВС 116")
                .contains("feedback-chat/7");
    }
}
