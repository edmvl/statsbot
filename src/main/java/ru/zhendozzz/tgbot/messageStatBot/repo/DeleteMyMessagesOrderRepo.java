package ru.zhendozzz.tgbot.messageStatBot.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.zhendozzz.tgbot.messageStatBot.entity.DeleteMyMessagesOrder;

import java.util.Optional;

@Repository
public interface DeleteMyMessagesOrderRepo extends JpaRepository<DeleteMyMessagesOrder, Long> {

    Optional<DeleteMyMessagesOrder> findFirstByChatIdAndUserIdAndStatusOrderByIdDesc(
            String chatId, String userId, String status);
}
