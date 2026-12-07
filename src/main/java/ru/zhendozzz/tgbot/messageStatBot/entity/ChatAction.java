package ru.zhendozzz.tgbot.messageStatBot.entity;

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;

/**
 * Настраиваемое действие чата: команда {@code .погладить} и форма
 * {@code погладил}. Хранится для конкретного чата.
 */
@Entity
@Data
@Table(name = "chat_action")
public class ChatAction {

    @Id
    @Column(name = "id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(name = "chat_id", nullable = false, length = 64)
    String chatId;

    /** Название действия без точки, в нижнем регистре: {@code погладить}. */
    @Column(name = "action_name", nullable = false, length = 32)
    String actionName;

    /** Форма в прошедшем времени: {@code погладил}. */
    @Column(name = "past_form", nullable = false, length = 100)
    String pastForm;
}
