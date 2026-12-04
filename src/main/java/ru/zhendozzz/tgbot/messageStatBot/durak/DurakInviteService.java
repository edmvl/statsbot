package ru.zhendozzz.tgbot.messageStatBot.durak;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Удаляет сообщения-приглашения, когда стол стартовал или закрылся. */
@Service
@Slf4j
public class DurakInviteService {

    private final MessageExecutor messageExecutor;

    public DurakInviteService(MessageExecutor messageExecutor) {
        this.messageExecutor = messageExecutor;
    }

    public void deleteInvites(DurakRoom room) {
        if (Objects.isNull(room)) {
            return;
        }
        List<DurakRoom.Invite> invites;
        synchronized (room) {
            if (room.invitesDeleted) {
                return;
            }
            room.invitesDeleted = true;
            invites = new ArrayList<>(room.invites);
        }
        for (DurakRoom.Invite invite : invites) {
            try {
                messageExecutor.deleteMessage(Long.valueOf(invite.chatId), invite.messageId);
            } catch (Exception e) {
                log.warn("durak: не удалось удалить приглашение {} в чате {}: {}",
                        invite.messageId, invite.chatId, e.getMessage());
            }
        }
    }
}
