package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatAction;
import ru.zhendozzz.tgbot.messageStatBot.entity.TgUser;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChatActionRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.UserRepo;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatActionServiceTest {

    private final ChatActionRepo actionRepo = mock(ChatActionRepo.class);
    private final UserRepo userRepo = mock(UserRepo.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final ChatActionService service =
            new ChatActionService(actionRepo, userRepo, messageExecutor);

    @Test
    void addNormalizesActionAndPastForm() {
        when(actionRepo.existsByChatIdAndActionNameIgnoreCase("-100", "погладить")).thenReturn(false);

        service.add("-100", ".Погладить", "  погладил  ");

        ArgumentCaptor<ChatAction> saved = ArgumentCaptor.forClass(ChatAction.class);
        verify(actionRepo).save(saved.capture());
        assertThat(saved.getValue().getChatId()).isEqualTo("-100");
        assertThat(saved.getValue().getActionName()).isEqualTo("погладить");
        assertThat(saved.getValue().getPastForm()).isEqualTo("погладил");
    }

    @Test
    void rejectsReservedAndDuplicateActions() {
        assertThatThrownBy(() -> service.add("-100", "топ", "топнул"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("служебной");

        when(actionRepo.existsByChatIdAndActionNameIgnoreCase("-100", "погладить")).thenReturn(true);
        assertThatThrownBy(() -> service.add("-100", "погладить", "погладил"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("уже добавлено");
    }

    @Test
    void replyActionNamesAuthorAndTarget() {
        ChatAction action = action("погладить", "погладил");
        when(actionRepo.findByChatIdOrderByActionNameAsc("-100")).thenReturn(List.of(action));

        Update update = mock(Update.class);
        Message command = mock(Message.class);
        Message reply = mock(Message.class);
        User target = mock(User.class);
        when(update.getMessage()).thenReturn(command);
        when(command.getReplyToMessage()).thenReturn(reply);
        when(reply.getFrom()).thenReturn(target);
        when(reply.getMessageId()).thenReturn(5);
        when(target.getId()).thenReturn(42L);
        when(target.getFirstName()).thenReturn("Пётр");
        when(target.getLastName()).thenReturn("Сидоров");
        when(userRepo.findById("42")).thenReturn(Optional.empty());

        service.executeCommand(dto(".погладить"), update);

        verify(messageExecutor).sendMessage(
                eq(-100L), eq("Иван Петров погладил Пётр Сидоров"), eq(5));
    }

    @Test
    void mentionActionFindsNameByUsername() {
        ChatAction action = action("погладить", "погладил");
        when(actionRepo.findByChatIdOrderByActionNameAsc("-100")).thenReturn(List.of(action));

        Update update = mock(Update.class);
        Message command = mock(Message.class);
        MessageEntity entity = mock(MessageEntity.class);
        when(update.getMessage()).thenReturn(command);
        when(command.getText()).thenReturn(".погладить @petr");
        when(command.getEntities()).thenReturn(List.of(entity));
        when(entity.getType()).thenReturn("mention");
        when(entity.getOffset()).thenReturn(11);
        when(entity.getLength()).thenReturn(5);

        TgUser target = new TgUser();
        target.setId("42");
        target.setFirstName("Пётр");
        target.setLastName("Сидоров");
        target.setUserName("petr");
        when(userRepo.findFirstByUserNameIgnoreCase("petr")).thenReturn(Optional.of(target));

        service.executeCommand(dto(".погладить @petr"), update);

        verify(messageExecutor).sendMessage(
                eq(-100L), eq("Иван Петров погладил Пётр Сидоров"), eq(10));
    }

    @Test
    void unknownOrUnaddressedActionDoesNothing() {
        ChatAction action = action("погладить", "погладил");
        when(actionRepo.findByChatIdOrderByActionNameAsc("-100")).thenReturn(List.of(action));

        service.executeCommand(dto(".обнять"), mock(Update.class));

        verify(messageExecutor, never()).sendMessage(eq(-100L), anyString(), eq(10));
    }

    @Test
    void asksForTargetWhenNobodyMentioned() {
        ChatAction action = action("погладить", "погладил");
        when(actionRepo.findByChatIdOrderByActionNameAsc("-100")).thenReturn(List.of(action));

        service.executeCommand(dto(".погладить"), mock(Update.class));

        verify(messageExecutor).sendMessage(
                eq(-100L), eq("Кого погладить? Ответьте на сообщение или укажите @ник."), eq(10));
    }

    private ChatAction action(String name, String pastForm) {
        ChatAction action = new ChatAction();
        action.setActionName(name);
        action.setPastForm(pastForm);
        return action;
    }

    private MessageDTO dto(String text) {
        return MessageDTO.builder()
                .chatId(-100L)
                .messageId(10)
                .userText(text)
                .userFirstName("Иван")
                .userLastName("Петров")
                .userName("ivan")
                .build();
    }
}
