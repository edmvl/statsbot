package ru.zhendozzz.tgbot.messageStatBot.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/** Очки и статистика игрока в дурака. */
@Data
@Entity
@Table(name = "durak_score")
public class DurakScore {

    @Id
    @Column(name = "user_id")
    private String userId;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "points")
    private int points;

    @Column(name = "wins")
    private int wins;

    @Column(name = "games")
    private int games;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
