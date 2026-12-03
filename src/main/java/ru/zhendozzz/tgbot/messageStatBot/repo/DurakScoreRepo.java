package ru.zhendozzz.tgbot.messageStatBot.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import ru.zhendozzz.tgbot.messageStatBot.entity.DurakScore;

import java.util.List;

@Repository
public interface DurakScoreRepo extends JpaRepository<DurakScore, String> {

    @Query(value = "select * from durak_score order by points desc, wins desc, updated_at asc limit 10",
            nativeQuery = true)
    List<DurakScore> findTop();
}
