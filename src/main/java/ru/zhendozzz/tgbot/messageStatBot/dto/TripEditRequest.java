package ru.zhendozzz.tgbot.messageStatBot.dto;

import lombok.Data;

@Data
public class TripEditRequest {
    private long chatId;
    private int messageId;
    private String text;
}
