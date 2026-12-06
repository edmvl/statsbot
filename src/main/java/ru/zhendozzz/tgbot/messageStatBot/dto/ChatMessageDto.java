package ru.zhendozzz.tgbot.messageStatBot.dto;

import java.time.LocalDateTime;

/**
 * Сообщение для страницы истории чата: данные из {@code log} + имя пользователя
 * из {@code users}.
 */
public interface ChatMessageDto {
    Long getId();
    LocalDateTime getDateTime();
    String getUserId();
    String getText();
    String getFirstName();
    String getLastName();
    String getUserName();
    String getAvatarPath();
    Integer getMessageId();
    /** Время последней правки или {@code null}. */
    LocalDateTime getEditedAt();
    /** Сообщение удалено ботом. */
    Boolean getDeleted();
    /** Тип записи: {@code chatbot} — человек, {@code service} — служебное, {@code bot} — сам бот. */
    String getLoggerType();
    /** Тип вложения: photo/document/sticker/voice/audio/video/animation/video_note. */
    String getFileType();
    /** file_id вложения в Telegram. */
    String getFile();
    /** Имя файла, если Telegram его отдал. */
    String getFileName();

    default String getFileTypeLabel() {
        String type = getFileType();
        if (type == null) {
            return "";
        }
        return switch (type) {
            case "photo" -> "Фото";
            case "document" -> "Документ";
            case "sticker" -> "Стикер";
            case "video_note" -> "Видеосообщение";
            case "video" -> "Видео";
            case "voice" -> "Голосовое сообщение";
            case "animation" -> "GIF";
            case "audio" -> "Аудио";
            default -> type;
        };
    }

    default String getFileIcon() {
        String type = getFileType();
        if (type == null) {
            return "📎";
        }
        return switch (type) {
            case "photo" -> "📷";
            case "document" -> "📄";
            case "sticker" -> "🎨";
            case "video_note" -> "🎥";
            case "video" -> "🎬";
            case "voice" -> "🎙";
            case "animation" -> "🖼";
            case "audio" -> "🎵";
            default -> "📎";
        };
    }
}
