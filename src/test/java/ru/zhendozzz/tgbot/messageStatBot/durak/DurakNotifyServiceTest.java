package ru.zhendozzz.tgbot.messageStatBot.durak;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class DurakNotifyServiceTest {

    @Test
    void sendsResultToInviteChatOnlyOnce() {
        MessageExecutor executor = mock(MessageExecutor.class);
        DurakNotifyService service = new DurakNotifyService(executor);

        DurakRoom room = new DurakRoom("R1", "Стол", "u1", 2);
        room.status = DurakRoom.Status.FINISHED;
        room.players.add(new DurakPlayer("u1", "Иван"));
        room.players.add(new DurakPlayer("u2", "Пётр"));
        room.loserId = "u2";
        room.resultChatId = "-100500";

        service.notifyResult(room);
        service.notifyResult(room);

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(executor).sendMessage(eq("-100500"), text.capture());
        verifyNoMoreInteractions(executor);
        assertThat(text.getValue())
                .contains("Иван")
                .contains("Пётр")
                .contains("В дураках");
    }
}
