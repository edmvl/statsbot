package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlacklistEntry;
import ru.zhendozzz.tgbot.messageStatBot.entity.FeedBack;
import ru.zhendozzz.tgbot.messageStatBot.repo.BlacklistEntryRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.FeedBackRepo;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BlacklistServiceTest {

    private final BlacklistEntryRepo repo = mock(BlacklistEntryRepo.class);
    private final FeedBackRepo feedBackRepo = mock(FeedBackRepo.class);
    private final BlacklistService service = new BlacklistService(repo, feedBackRepo);

    @Test
    void addsNormalizedEntryFromFeedback() {
        FeedBack feedback = new FeedBack();
        feedback.setId(7L);
        feedback.setTargetUserId("777");
        feedback.setPhone("8 (912) 345-67-89");
        feedback.setCarNumber("а123вс 116");
        when(feedBackRepo.findById(7L)).thenReturn(Optional.of(feedback));

        boolean added = service.addFromFeedback(7L, "42");

        ArgumentCaptor<BlacklistEntry> captor = ArgumentCaptor.forClass(BlacklistEntry.class);
        verify(repo).save(captor.capture());
        assertThat(added).isTrue();
        assertThat(captor.getValue().getTargetUserId()).isEqualTo("777");
        assertThat(captor.getValue().getPhone()).isEqualTo("9123456789");
        assertThat(captor.getValue().getCarNumber()).isEqualTo("А123ВС116");
        assertThat(captor.getValue().getFeedbackId()).isEqualTo(7L);
    }

    @Test
    void doesNotDuplicateFeedbackEntry() {
        when(feedBackRepo.findById(7L)).thenReturn(Optional.of(new FeedBack()));
        when(repo.existsByFeedbackId(7L)).thenReturn(true);

        boolean added = service.addFromFeedback(7L, "42");

        assertThat(added).isFalse();
        verify(repo, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsEmptyData() {
        when(feedBackRepo.findById(7L)).thenReturn(Optional.of(new FeedBack()));

        assertThatThrownBy(() -> service.addFromFeedback(7L, "42"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void findsMatchesBySenderPhoneCarAndIdText() {
        BlacklistEntry bySender = entry(1L, "777", null, null, 10L);
        BlacklistEntry byPhone = entry(2L, null, "9123456789", null, 11L);
        BlacklistEntry byCar = entry(3L, null, null, "А123ВС116", 12L);
        BlacklistEntry byIdText = entry(4L, "555", null, null, 13L);
        when(repo.findAll()).thenReturn(List.of(bySender, byPhone, byCar, byIdText));

        List<BlacklistEntry> matches = service.findMatches(
                "777", "машина а123вс 116, телефон 8 (912) 345-67-89, ID 555");

        assertThat(matches).containsExactly(bySender, byPhone, byCar, byIdText);
    }

    private BlacklistEntry entry(Long id, String target, String phone, String car, Long feedbackId) {
        BlacklistEntry entry = new BlacklistEntry();
        entry.setId(id);
        entry.setTargetUserId(target);
        entry.setPhone(phone);
        entry.setCarNumber(car);
        entry.setFeedbackId(feedbackId);
        return entry;
    }
}
