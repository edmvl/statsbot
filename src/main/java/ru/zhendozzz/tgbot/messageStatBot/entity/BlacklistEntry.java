package ru.zhendozzz.tgbot.messageStatBot.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * Запись чёрного списка («доски позора»). Одно обращение может добавить
 * пользователя, телефон и номер машины; у одного человека может быть много записей.
 */
@Entity
@Data
@Table(name = "blacklist_entry")
public class BlacklistEntry {

    @Id
    @Column(name = "id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "target_user_id")
    private String targetUserId;

    @Column(name = "phone")
    private String phone;

    @Column(name = "car_number")
    private String carNumber;

    @Column(name = "feedback_id")
    private Long feedbackId;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
