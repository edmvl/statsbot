package ru.zhendozzz.tgbot.messageStatBot.durak;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Хранит состояние столов дурака в PostgreSQL ({@code durak_room.state}, jsonb),
 * чтобы партии переживали рестарт приложения.
 */
@Slf4j
@Component
@DependsOn("flywayInitializer")
public class DurakRoomStore {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public DurakRoomStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void save(DurakRoom room) {
        try {
            String state = objectMapper.writeValueAsString(DurakRoomState.from(room));
            jdbc.update("""
                            insert into durak_room (room_id, state, updated_at)
                            values (?, ?::jsonb, now())
                            on conflict (room_id) do update
                            set state = excluded.state, updated_at = now()
                            """,
                    room.id, state);
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось сохранить стол " + room.id, e);
        }
    }

    public void delete(String roomId) {
        jdbc.update("delete from durak_room where room_id = ?", roomId);
    }

    /** Столы, обновлявшиеся за последние семь дней; битые записи пропускаем. */
    public List<DurakRoom> loadAll() {
        List<DurakRoom> rooms = new ArrayList<>();
        jdbc.query("select state::text from durak_room where updated_at > now() - interval '7 days'",
                rs -> {
                    try {
                        rooms.add(objectMapper.readValue(rs.getString(1), DurakRoomState.class).toRoom());
                    } catch (Exception e) {
                        log.warn("durak: не удалось восстановить стол: {}", e.getMessage());
                    }
                });
        return rooms;
    }
}
