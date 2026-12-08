package ru.zhendozzz.tgbot.messageStatBot.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.zhendozzz.tgbot.messageStatBot.entity.CustomCommand;

import java.util.List;
import java.util.Optional;

@Repository
public interface CustomCommandRepo extends JpaRepository<CustomCommand, Long> {

    List<CustomCommand> findByChatIdOrderByCommandNameAsc(String chatId);

    List<CustomCommand> findByChatIdAndCreatedByOrderByCommandNameAsc(String chatId, String createdBy);

    Optional<CustomCommand> findFirstByChatIdAndCommandNameIgnoreCase(String chatId, String commandName);

    boolean existsByChatIdAndCommandNameIgnoreCase(String chatId, String commandName);
}
