package ru.zhendozzz.tgbot.messageStatBot.durak;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.zhendozzz.tgbot.messageStatBot.entity.DurakScore;
import ru.zhendozzz.tgbot.messageStatBot.repo.DurakScoreRepo;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Очки за партии: победители получают +3, проигравший — 0, но партия засчитывается всем.
 * Начисление идёт ровно один раз на комнату ({@link DurakRoom#scored}).
 */
@Slf4j
@Service
public class DurakScoreService {

    public static final int POINTS_FOR_WIN = 3;

    private final DurakScoreRepo repo;

    public DurakScoreService(DurakScoreRepo repo) {
        this.repo = repo;
    }

    @Transactional
    public void awardIfFinished(DurakRoom room) {
        synchronized (room) {
            if (room.status != DurakRoom.Status.FINISHED || room.scored) {
                return;
            }
            LocalDateTime now = LocalDateTime.now();
            List<DurakScore> scores = new ArrayList<>();
            for (DurakPlayer player : room.players) {
                DurakScore score = repo.findById(player.id).orElseGet(() -> {
                    DurakScore created = new DurakScore();
                    created.setUserId(player.id);
                    return created;
                });
                score.setUserName(player.name);
                score.setGames(score.getGames() + 1);
                if (room.loserId != null && !player.id.equals(room.loserId) && !player.forfeited) {
                    score.setWins(score.getWins() + 1);
                    score.setPoints(score.getPoints() + POINTS_FOR_WIN);
                }
                score.setUpdatedAt(now);
                scores.add(score);
            }
            repo.saveAll(scores);
            room.scored = true;
            log.info("durak: партия {} завершена, очки начислены", room.id);
        }
    }

    /** Топ-10 для Mini App: без рук и id, только имена и очки. */
    public List<Map<String, Object>> top() {
        List<Map<String, Object>> result = new ArrayList<>();
        int place = 1;
        for (DurakScore score : repo.findTop()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("place", place++);
            item.put("name", score.getUserName());
            item.put("points", score.getPoints());
            item.put("wins", score.getWins());
            item.put("games", score.getGames());
            result.add(item);
        }
        return result;
    }
}
