package ru.zhendozzz.tgbot.messageStatBot.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlockedUser;

import java.util.List;

@Repository
public interface BlockedUserRepo extends JpaRepository<BlockedUser, String> {

    List<BlockedUser> findAllByOrderByBlockedAtDesc();

    boolean existsByUserId(String userId);
}
