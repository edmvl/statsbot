package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import ru.zhendozzz.tgbot.messageStatBot.entity.Challenge;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChallengeReg;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChallengeRegRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChallengeRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChallengeServiceTest {

    private final ChallengeRepo challengeRepo = mock(ChallengeRepo.class);
    private final ChallengeRegRepo challengeRegRepo = mock(ChallengeRegRepo.class);
    private final LogRepo logRepo = mock(LogRepo.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final ChallengeService service =
            new ChallengeService(challengeRepo, challengeRegRepo, logRepo, messageExecutor);

    @Test
    void startSendsParticipationButton() {
        when(challengeRepo.findByChatIdAndDateTimeEndAfterAndFinished(
                eq("-100"), any(LocalDateTime.class), eq(false))).thenReturn(null);
        when(challengeRepo.save(any(Challenge.class))).thenAnswer(invocation -> {
            Challenge challenge = invocation.getArgument(0);
            challenge.setId(7L);
            return challenge;
        });

        service.start(null, "-100", "Чат", LocalDateTime.now(),
                LocalDateTime.now().plusDays(1), "Розыгрыш");

        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(messageExecutor).sendMessage(sent.capture());
        assertThat(sent.getValue().getText()).contains("Участвовать").contains("До ");
        assertThat(sent.getValue().getReplyMarkup()).isNotNull();
    }

    @Test
    void finishDeletesAnnouncementMessage() {
        Challenge nearest = new Challenge();
        nearest.setId(7L);
        nearest.setChatId("-100");
        nearest.setMessageId(55);
        nearest.setDescription("Розыгрыш");
        nearest.setFinished(false);
        nearest.setDateTimeEnd(LocalDateTime.now().minusMinutes(1));
        when(challengeRepo.findByChatIdAndDateTimeEndLessThanAndFinished(
                eq("-100"), any(LocalDateTime.class), eq(false))).thenReturn(nearest);
        when(challengeRegRepo.findByChallengeId(7L)).thenReturn(List.of());

        service.finish("-100");

        verify(messageExecutor).deleteMessage(-100L, 55);
        verify(messageExecutor).sendMessage("-100", "Закончился Розыгрыш");
        verify(challengeRepo).save(nearest);
    }

    @Test
    void callbackRegistersUserAndShowsPopup() {
        Challenge challenge = new Challenge();
        challenge.setId(7L);
        challenge.setFinished(false);
        challenge.setDateTimeEnd(LocalDateTime.now().plusDays(1));
        when(challengeRepo.findById(7L)).thenReturn(Optional.of(challenge));

        User user = new User(1L, "Иван", false);
        CallbackQuery query = new CallbackQuery();
        query.setId("cb1");
        query.setData("challenge_reg:7");
        query.setFrom(user);

        service.handleCallback(query);

        verify(challengeRegRepo).save(any(ChallengeReg.class));
        verify(messageExecutor).answerCallbackQuery("cb1", "Вы зарегистрированы", true);
    }

    @Test
    void callbackUpdatesParticipationCountOnButton() {
        Challenge challenge = new Challenge();
        challenge.setId(7L);
        challenge.setChatId("-100");
        challenge.setMessageId(55);
        challenge.setFinished(false);
        challenge.setDateTimeEnd(LocalDateTime.now().plusDays(1));
        when(challengeRepo.findById(7L)).thenReturn(Optional.of(challenge));
        when(challengeRegRepo.countByChallengeId(7L)).thenReturn(3L);

        User user = new User(1L, "Иван", false);
        CallbackQuery query = new CallbackQuery();
        query.setId("cb3");
        query.setData("challenge_reg:7");
        query.setFrom(user);

        service.handleCallback(query);

        ArgumentCaptor<InlineKeyboardMarkup> captor = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(messageExecutor).editMessageReplyMarkup(eq("-100"), eq(55), captor.capture());
        assertThat(captor.getValue().getKeyboard().get(0).get(0).getText())
                .isEqualTo("Участвовать (3)");
    }

    @Test
    void registrationsAreReturnedNewestFirst() {
        ChallengeReg newer = new ChallengeReg();
        newer.setId(2L);
        newer.setUserId("2");
        ChallengeReg older = new ChallengeReg();
        older.setId(1L);
        older.setUserId("1");
        when(challengeRegRepo.findByChallengeIdOrderByIdDesc(7L)).thenReturn(List.of(newer, older));

        assertThat(service.findRegistrations(7L)).containsExactly(newer, older);
        verify(challengeRegRepo).findByChallengeIdOrderByIdDesc(7L);
    }

    @Test
    void callbackDoesNotRegisterTwice() {
        Challenge challenge = new Challenge();
        challenge.setId(7L);
        challenge.setFinished(false);
        challenge.setDateTimeEnd(LocalDateTime.now().plusDays(1));
        when(challengeRepo.findById(7L)).thenReturn(Optional.of(challenge));
        when(challengeRegRepo.findByChallengeIdAndAndUserId(7L, "1"))
                .thenReturn(new ChallengeReg());

        User user = new User(1L, "Иван", false);
        CallbackQuery query = new CallbackQuery();
        query.setId("cb2");
        query.setData("challenge_reg:7");
        query.setFrom(user);

        service.handleCallback(query);

        verify(challengeRegRepo, never()).save(any());
        verify(messageExecutor).answerCallbackQuery("cb2", "Вы уже зарегистрированы", true);
    }
}
