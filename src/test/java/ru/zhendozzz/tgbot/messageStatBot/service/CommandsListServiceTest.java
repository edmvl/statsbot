package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.zhendozzz.tgbot.messageStatBot.dto.MessageDTO;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatAction;
import ru.zhendozzz.tgbot.messageStatBot.entity.CustomCommand;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommandsListServiceTest {

    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final ChatActionService chatActionService = mock(ChatActionService.class);
    private final CustomCommandService customCommandService = mock(CustomCommandService.class);
    private final ChatAdminService chatAdminService = mock(ChatAdminService.class);
    private final CommandsListService service =
            new CommandsListService(messageExecutor, chatActionService, customCommandService, chatAdminService);

    @Test
    void listsStaticActionsAndPaidCommands() {
        ChatAction action = new ChatAction();
        action.setActionName("погладить");
        action.setPastForm("погладил");
        when(chatActionService.findAll("-100")).thenReturn(List.of(action));

        CustomCommand command = new CustomCommand();
        command.setCommandName("привет");
        command.setCreatedBy("1");
        when(customCommandService.findAll("-100", "1")).thenReturn(List.of(command));

        service.executeCommand(dto(".команды"), mock(Update.class));

        ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
        verify(messageExecutor, atLeastOnce()).sendMessage(eq(-100L), messages.capture());
        String all = String.join("\n", messages.getAllValues());
        assertThat(all)
                .contains("Доступные команды:")
                .contains(".топ")
                .contains(".погладить — погладил")
                .contains(".привет");
        assertThat(all).doesNotContain(".бан");
        verify(messageExecutor).deleteMessage(-100L, 10);
    }

    @Test
    void showsAdminCommandsOnlyToAdmin() {
        when(chatAdminService.isAdmin(-100L, 1L)).thenReturn(true);

        service.executeCommand(dto(".команды"), mock(Update.class));

        ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
        verify(messageExecutor, atLeastOnce()).sendMessage(eq(-100L), messages.capture());
        assertThat(String.join("\n", messages.getAllValues())).contains(".бан");
    }

    private MessageDTO dto(String text) {
        return MessageDTO.builder()
                .chatId(-100L)
                .messageId(10)
                .userId(1L)
                .userText(text)
                .build();
    }
}
