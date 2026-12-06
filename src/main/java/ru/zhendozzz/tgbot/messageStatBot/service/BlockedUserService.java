package ru.zhendozzz.tgbot.messageStatBot.service;

import org.springframework.stereotype.Service;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlockedUser;
import ru.zhendozzz.tgbot.messageStatBot.repo.BlockedUserRepo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Глобальные блокировки пользователей Mini App. */
@Service
public class BlockedUserService {

    private final BlockedUserRepo repo;

    public BlockedUserService(BlockedUserRepo repo) {
        this.repo = repo;
    }

    public boolean isBlocked(String userId) {
        return Objects.nonNull(userId) && !userId.isBlank() && repo.existsByUserId(userId);
    }

    public BlockedUser find(String userId) {
        return Objects.isNull(userId) ? null : repo.findById(userId).orElse(null);
    }

    public List<BlockedUser> findAll() {
        return repo.findAllByOrderByBlockedAtDesc();
    }

    public void block(String userId, String userName, String reason, String adminId) {
        String normalized = Objects.toString(userId, "").trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Не указан user id");
        }
        BlockedUser blocked = repo.findById(normalized).orElseGet(BlockedUser::new);
        blocked.setUserId(normalized);
        blocked.setUserName(Objects.toString(userName, "").trim());
        blocked.setReason(Objects.toString(reason, "").trim());
        blocked.setBlockedBy(Objects.toString(adminId, ""));
        blocked.setBlockedAt(LocalDateTime.now());
        repo.save(blocked);
    }

    public void unblock(String userId) {
        if (Objects.nonNull(userId) && repo.existsById(userId)) {
            repo.deleteById(userId);
        }
    }
}
