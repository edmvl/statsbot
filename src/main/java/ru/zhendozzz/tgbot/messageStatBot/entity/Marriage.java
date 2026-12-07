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
 * Брак в чате: два участника, дата заключения и (если развелись) дата расторжения.
 * Ник и имя сохраняются на момент брака, чтобы свидетельство не менялось задним числом.
 */
@Entity
@Data
@Table(name = "marriage")
public class Marriage {

    @Id
    @Column(name = "id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(name = "chat_id", nullable = false, length = 64)
    String chatId;

    @Column(name = "user1_id", nullable = false, length = 64)
    String user1Id;

    @Column(name = "user2_id", nullable = false, length = 64)
    String user2Id;

    @Column(name = "user1_name", length = 255)
    String user1Name;

    @Column(name = "user2_name", length = 255)
    String user2Name;

    @Column(name = "user1_username", length = 64)
    String user1Username;

    @Column(name = "user2_username", length = 64)
    String user2Username;

    @Column(name = "married_at", nullable = false)
    LocalDateTime marriedAt;

    @Column(name = "divorced_at")
    LocalDateTime divorcedAt;

    @Column(name = "created_by", length = 64)
    String createdBy;
}
