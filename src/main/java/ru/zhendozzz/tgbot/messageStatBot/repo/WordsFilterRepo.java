package ru.zhendozzz.tgbot.messageStatBot.repo;

import ru.zhendozzz.tgbot.messageStatBot.entity.WordsFilter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WordsFilterRepo extends JpaRepository<WordsFilter, Long> {

    List<WordsFilter> findByChatIdOrderByIdAsc(String chatId);

    boolean existsByChatIdAndWordIgnoreCase(String chatId, String word);

    Optional<WordsFilter> findByIdAndChatId(Long id, String chatId);
}
