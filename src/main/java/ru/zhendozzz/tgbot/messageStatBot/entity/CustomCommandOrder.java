package ru.zhendozzz.tgbot.messageStatBot.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/** Счёт на покупку кастомной команды (10 звёзд). */
@Entity
@Data
@Table(name = "custom_command_order")
public class CustomCommandOrder {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PAID = "PAID";

    @Id
    @Column(name = "id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(name = "chat_id", nullable = false, length = 64)
    String chatId;

    @Column(name = "creator_id", nullable = false, length = 64)
    String creatorId;

    @Column(name = "command_name", nullable = false, length = 32)
    String commandName;

    @Column(name = "response_text", nullable = false, columnDefinition = "text")
    String responseText;

    @Column(name = "amount", nullable = false)
    Integer amount;

    @Column(name = "status", nullable = false, length = 16)
    String status = STATUS_PENDING;

    @Column(name = "charge_id", length = 128)
    String chargeId;

    @Column(name = "created_at", nullable = false)
    LocalDateTime createdAt;

    @Column(name = "paid_at")
    LocalDateTime paidAt;
}
