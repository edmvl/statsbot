package ru.zhendozzz.tgbot.messageStatBot.durak;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Системные сообщения о партии. Итог уходит в чат, куда отправляли приглашение,
 * либо в явно заданный {@code durak.system-chat-id}.
 */
@Service
@Slf4j
public class DurakNotifyService {

    private final MessageExecutor messageExecutor;

    @Value("${durak.system-chat-id:}")
    private String systemChatId;

    public DurakNotifyService(MessageExecutor messageExecutor) {
        this.messageExecutor = messageExecutor;
    }

    public void notifyResult(DurakRoom room) {
        if (Objects.isNull(room) || room.status != DurakRoom.Status.FINISHED) {
            return;
        }
        String target = firstNonBlank(systemChatId, room.resultChatId);
        if (Objects.isNull(target)) {
            return;
        }

        String text;
        synchronized (room) {
            if (room.resultNotified) {
                return;
            }
            room.resultNotified = true;
            text = resultText(room);
        }

        try {
            messageExecutor.sendMessage(target, text);
        } catch (Exception e) {
            synchronized (room) {
                room.resultNotified = false;
            }
            log.warn("durak: не удалось отправить итог партии {} в чат {}: {}",
                    room.id, target, e.getMessage());
        }
    }

    private String resultText(DurakRoom room) {
        List<String> winners = Objects.isNull(room.loserId)
                ? List.of()
                : room.players.stream()
                .filter(player -> !player.id.equals(room.loserId))
                .map(player -> player.name)
                .collect(Collectors.toList());
        String loser = room.players.stream()
                .filter(player -> player.id.equals(room.loserId))
                .map(player -> player.name)
                .findFirst()
                .orElse(null);

        StringBuilder text = new StringBuilder();
        text.append("🏁 Дурак — итог партии\n");
        text.append("Стол: ").append(Objects.toString(room.name, room.id))
                .append(" (").append(room.id).append(")\n\n");
        text.append("🏆 Победили: ")
                .append(winners.isEmpty() ? "—" : String.join(", ", winners));
        text.append("\n");
        if (Objects.isNull(loser)) {
            text.append("🤝 Ничья: дурака нет.");
        } else {
            text.append("🃏 В дураках: ").append(loser);
        }
        return text.toString();
    }

    private String firstNonBlank(String first, String second) {
        if (Objects.nonNull(first) && !first.isBlank()) {
            return first;
        }
        if (Objects.nonNull(second) && !second.isBlank()) {
            return second;
        }
        return null;
    }
}
