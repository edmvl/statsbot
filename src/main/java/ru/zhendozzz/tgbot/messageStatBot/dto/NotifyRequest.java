package ru.zhendozzz.tgbot.messageStatBot.dto;

import lombok.Data;

@Data
public class NotifyRequest {

    /** Текст уведомления. */
    private String text;

    /** Ссылка для кнопки (только vk.com). */
    private String url;

    /** Подпись кнопки. */
    private String buttonText;
}
