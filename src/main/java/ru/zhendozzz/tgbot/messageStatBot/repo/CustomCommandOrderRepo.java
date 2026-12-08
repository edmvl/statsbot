package ru.zhendozzz.tgbot.messageStatBot.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.zhendozzz.tgbot.messageStatBot.entity.CustomCommandOrder;

import java.util.Optional;

@Repository
public interface CustomCommandOrderRepo extends JpaRepository<CustomCommandOrder, Long> {

    Optional<CustomCommandOrder> findFirstByChatIdAndCommandNameIgnoreCaseAndStatusOrderByIdDesc(
            String chatId, String commandName, String status);
}
