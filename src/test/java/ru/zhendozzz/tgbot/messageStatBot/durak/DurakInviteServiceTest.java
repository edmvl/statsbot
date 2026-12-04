package ru.zhendozzz.tgbot.messageStatBot.durak;

import org.junit.jupiter.api.Test;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class DurakInviteServiceTest {

    @Test
    void deletesAllInvitesOnlyOnce() {
        MessageExecutor executor = mock(MessageExecutor.class);
        DurakInviteService service = new DurakInviteService(executor);

        DurakRoom room = new DurakRoom("R1", "Стол", "u1", 2);
        room.invites.add(new DurakRoom.Invite("-100", 10));
        room.invites.add(new DurakRoom.Invite("-200", 11));

        service.deleteInvites(room);
        service.deleteInvites(room);

        verify(executor).deleteMessage(-100L, 10);
        verify(executor).deleteMessage(-200L, 11);
        verifyNoMoreInteractions(executor);
    }
}
