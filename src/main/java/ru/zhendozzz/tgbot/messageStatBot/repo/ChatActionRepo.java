package ru.zhendozzz.tgbot.messageStatBot.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatAction;

import java.util.List;
import java.util.Optional;

@Repository
public interface ChatActionRepo extends JpaRepository<ChatAction, Long> {

    List<ChatAction> findByChatIdOrderByActionNameAsc(String chatId);

    Optional<ChatAction> findByIdAndChatId(Long id, String chatId);

    boolean existsByChatIdAndActionNameIgnoreCase(String chatId, String actionName);
}
