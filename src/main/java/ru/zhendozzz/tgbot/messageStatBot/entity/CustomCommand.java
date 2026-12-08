package ru.zhendozzz.tgbot.messageStatBot.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.LocalDateTime;

/** Активная кастомная команда чата, оплаченная звёздами. */
@Entity
@Data
@Table(name = "custom_command")
public class CustomCommand {

    @Id
    @Column(name = "id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(name = "chat_id", nullable = false, length = 64)
    String chatId;

    @Column(name = "command_name", nullable = false, length = 32)
    String commandName;

    @Column(name = "response_text", nullable = false, columnDefinition = "text")
    String responseText;

    @Column(name = "created_by", length = 64)
    String createdBy;

    @Column(name = "created_at", nullable = false)
    LocalDateTime createdAt;
}
