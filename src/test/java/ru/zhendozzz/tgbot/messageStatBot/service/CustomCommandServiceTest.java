package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.CustomCommand;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.CustomCommandRepo;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomCommandServiceTest {

    private final CustomCommandRepo commandRepo = mock(CustomCommandRepo.class);
    private final ChatActionService chatActionService = mock(ChatActionService.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final CustomCommandService service = new CustomCommandService(
            commandRepo, chatActionService, messageExecutor);

    @Test
    void addCommandCreatesCommandForFree() {
        service.executeCommand(dto(".добавитькоманду привет Привет, мир!"), mock(Update.class));

        ArgumentCaptor<CustomCommand> saved = ArgumentCaptor.forClass(CustomCommand.class);
        verify(commandRepo).save(saved.capture());
        assertThat(saved.getValue().getCommandName()).isEqualTo("привет");
        assertThat(saved.getValue().getResponseText()).isEqualTo("Привет, мир!");
        assertThat(saved.getValue().getCreatedBy()).isEqualTo("1");
        verify(messageExecutor).sendMessage(eq(-100L), contains("добавлена"), eq(10));
    }

    @Test
    void commandRespondsOnlyToCreator() {
        CustomCommand command = new CustomCommand();
        command.setCommandName("привет");
        command.setResponseText("Привет, мир!");
        command.setCreatedBy("1");
        when(commandRepo.findFirstByChatIdAndCommandNameIgnoreCase("-100", "привет"))
                .thenReturn(Optional.of(command));

        service.executeCommand(dto(".привет", 2L), mock(Update.class));
        verify(messageExecutor, never()).sendMessage(-100L, "Привет, мир!", 10);

        service.executeCommand(dto(".привет", 1L), mock(Update.class));
        verify(messageExecutor).sendMessage(-100L, "Привет, мир!", 10);
    }

    @Test
    void reservedNameIsRejectedWithoutSaving() {
        service.executeCommand(dto(".добавитькоманду топ Топ!"), mock(Update.class));

        verify(commandRepo, never()).save(any());
        verify(messageExecutor).sendMessage(eq(-100L), contains("служебной"), eq(10));
    }

    private MessageDTO dto(String text) {
        return dto(text, 1L);
    }

    private MessageDTO dto(String text, Long userId) {
        return MessageDTO.builder()
                .chatId(-100L)
                .messageId(10)
                .userId(userId)
                .userText(text)
                .build();
    }
}
