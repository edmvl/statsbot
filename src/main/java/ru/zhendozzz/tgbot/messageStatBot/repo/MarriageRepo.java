package ru.zhendozzz.tgbot.messageStatBot.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import ru.zhendozzz.tgbot.messageStatBot.entity.Marriage;

import java.util.List;
import java.util.Optional;

@Repository
public interface MarriageRepo extends JpaRepository<Marriage, Long> {

    /** Активные браки, в которых участник — один из супругов. */
    @Query("select m from Marriage m where m.chatId = :chatId and m.divorcedAt is null "
            + "and (m.user1Id = :userId or m.user2Id = :userId) order by m.marriedAt desc")
    List<Marriage> findActiveByUser(@Param("chatId") String chatId,
                                    @Param("userId") String userId);

    /** Активный брак конкретной пары (порядок супругов не важен). */
    @Query("select m from Marriage m where m.chatId = :chatId and m.divorcedAt is null "
            + "and ((m.user1Id = :first and m.user2Id = :second) "
            + "or (m.user1Id = :second and m.user2Id = :first))")
    Optional<Marriage> findActivePair(@Param("chatId") String chatId,
                                      @Param("first") String first,
                                      @Param("second") String second);

    /** Самые длительные активные браки: старые сверху. */
    List<Marriage> findTop3ByChatIdAndDivorcedAtIsNullOrderByMarriedAtAsc(String chatId);
}
