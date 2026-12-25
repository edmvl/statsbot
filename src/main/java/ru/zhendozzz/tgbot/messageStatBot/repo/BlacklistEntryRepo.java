package ru.zhendozzz.tgbot.messageStatBot.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlacklistEntry;

import java.util.List;
import java.util.Optional;

@Repository
public interface BlacklistEntryRepo extends JpaRepository<BlacklistEntry, Long> {

    List<BlacklistEntry> findAllByOrderByCreatedAtDesc();

    Optional<BlacklistEntry> findFirstByFeedbackId(Long feedbackId);

    boolean existsByFeedbackId(Long feedbackId);
}
