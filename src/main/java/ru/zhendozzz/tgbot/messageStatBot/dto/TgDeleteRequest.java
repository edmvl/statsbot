package ru.zhendozzz.tgbot.messageStatBot.dto;

import lombok.Data;

@Data
public class TgDeleteRequest {
    private long chatId;
    private int messageId;
}
