package ru.zhendozzz.tgbot.messageStatBot.service;

import org.springframework.stereotype.Service;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlacklistEntry;
import ru.zhendozzz.tgbot.messageStatBot.entity.FeedBack;
import ru.zhendozzz.tgbot.messageStatBot.repo.BlacklistEntryRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.FeedBackRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.BlacklistNormalizer;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Чёрный список («доска позора») и поиск совпадений в сообщениях. */
@Service
public class BlacklistService {

    /** Публичная страница доски позора (только из Telegram). */
    public static final String BOARD_URL = "https://api.zhendozzz.ru/app/blacklist";

    private final BlacklistEntryRepo repo;
    private final FeedBackRepo feedBackRepo;

    public BlacklistService(BlacklistEntryRepo repo, FeedBackRepo feedBackRepo) {
        this.repo = repo;
        this.feedBackRepo = feedBackRepo;
    }

    public List<BlacklistEntry> findAll() {
        return repo.findAllByOrderByCreatedAtDesc();
    }

    public boolean isBlacklisted(Long feedbackId) {
        return Objects.nonNull(feedbackId) && repo.existsByFeedbackId(feedbackId);
    }

    /**
     * Добавляет в чёрный список данные из обращения. Повторный вызов по тому же
     * обращению ничего не дублирует. Одна запись может содержать сразу пользователя,
     * телефон и номер машины; у человека за разные обращения записей может быть много.
     */
    public boolean addFromFeedback(Long feedbackId, String adminId) {
        FeedBack feedback = feedBackRepo.findById(feedbackId)
                .orElseThrow(() -> new IllegalArgumentException("Обращение не найдено"));
        if (repo.existsByFeedbackId(feedbackId)) {
            return false;
        }
        String target = Objects.toString(feedback.getTargetUserId(), "").trim();
        String phone = BlacklistNormalizer.normalizePhone(feedback.getPhone());
        String car = BlacklistNormalizer.normalizeCar(feedback.getCarNumber());
        boolean noPhone = phone.isEmpty();
        boolean noCar = car.isEmpty();
        if (target.isEmpty() && noPhone && noCar) {
            throw new IllegalArgumentException("В обращении нет пользователя, телефона или номера машины");
        }
        BlacklistEntry entry = new BlacklistEntry();
        entry.setTargetUserId(target.isEmpty() ? null : target);
        entry.setPhone(noPhone ? null : phone);
        entry.setCarNumber(noCar ? null : car);
        entry.setFeedbackId(feedbackId);
        entry.setCreatedBy(adminId);
        entry.setCreatedAt(LocalDateTime.now());
        repo.save(entry);
        return true;
    }

    /**
     * Ищет записи чёрного списка по отправителю, упоминанию его ID, телефону
     * или номеру машины в тексте сообщения.
     */
    public List<BlacklistEntry> findMatches(String senderId, String text) {
        List<BlacklistEntry> entries = repo.findAll();
        if (entries.isEmpty()) {
            return List.of();
        }
        Set<String> phones = BlacklistNormalizer.extractPhones(text);
        String normalizedText = BlacklistNormalizer.normalizeCar(text);
        List<BlacklistEntry> matches = new ArrayList<>();
        for (BlacklistEntry entry : entries) {
            boolean matched = false;
            if (entry.getTargetUserId() != null && !entry.getTargetUserId().isBlank()) {
                matched = entry.getTargetUserId().equals(senderId)
                        || BlacklistNormalizer.mentionsId(text, entry.getTargetUserId());
            }
            if (!matched && entry.getPhone() != null && !entry.getPhone().isBlank()) {
                matched = phones.contains(entry.getPhone());
            }
            if (!matched && entry.getCarNumber() != null && !entry.getCarNumber().isBlank()) {
                matched = normalizedText.contains(entry.getCarNumber());
            }
            if (matched) {
                matches.add(entry);
            }
        }
        return matches;
    }
}
