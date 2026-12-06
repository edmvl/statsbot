package ru.zhendozzz.tgbot.messageStatBot.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/** Глобальная блокировка пользователя в Mini App и отправке жалоб. */
@Entity
@Data
@Table(name = "blocked_user")
public class BlockedUser {

    @Id
    @Column(name = "user_id")
    private String userId;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "reason")
    private String reason;

    @Column(name = "blocked_by")
    private String blockedBy;

    @Column(name = "blocked_at")
    private LocalDateTime blockedAt;
}
