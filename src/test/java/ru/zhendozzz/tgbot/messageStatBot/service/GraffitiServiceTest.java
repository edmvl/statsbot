package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatOptionDto;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GraffitiServiceTest {

    private final LogRepo logRepo = mock(LogRepo.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);
    private final GraffitiService service = new GraffitiService(logRepo, messageExecutor);

    @BeforeEach
    void authorName() {
        when(logRepo.findUserNameByUserId("1")).thenReturn(List.of("Иван Петров (@ivan)"));
        ReflectionTestUtils.setField(service, "botUsername", "test_bot");
    }

    @Test
    void sendsPngToDirectMessages() {
        when(messageExecutor.sendMediaFiles(eq("1"), eq("🎨 Граффити от Иван Петров (@ivan)"), anyList(), any(InlineKeyboardMarkup.class)))
                .thenReturn("42");

        service.send(pngDataUrl(), "dm", 1L);

        verify(messageExecutor).sendMediaFiles(eq("1"), eq("🎨 Граффити от Иван Петров (@ivan)"), anyList(), any(InlineKeyboardMarkup.class));
    }

    @Test
    void sendsPngToGroupWhereUserIsMember() {
        when(messageExecutor.getUserStatusInChat("-100", "1")).thenReturn("member");
        when(messageExecutor.sendMediaFiles(eq("-100"), eq("🎨 Граффити от Иван Петров (@ivan)"), anyList(), any(InlineKeyboardMarkup.class)))
                .thenReturn("42");

        service.send(pngDataUrl(), "-100", 1L);

        ArgumentCaptor<InlineKeyboardMarkup> markup = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(messageExecutor).sendMediaFiles(
                eq("-100"), eq("🎨 Граффити от Иван Петров (@ivan)"), anyList(), markup.capture());
        InlineKeyboardButton button = markup.getValue().getKeyboard().get(0).get(0);
        assertThat(button.getText()).isEqualTo("Нарисовать свое граффити");
        assertThat(button.getUrl()).contains("startapp=graffiti_-100");
    }

    @Test
    void rejectsGroupWhereUserIsNotMember() {
        when(messageExecutor.getUserStatusInChat("-100", "1")).thenReturn("left");

        assertThatThrownBy(() -> service.send(pngDataUrl(), "-100", 1L))
                .isInstanceOf(GraffitiService.GraffitiException.class)
                .extracting("status").isEqualTo(403);
    }

    @Test
    void rejectsInvalidDataUrl() {
        assertThatThrownBy(() -> service.send("not-an-image", "dm", 1L))
                .isInstanceOf(GraffitiService.GraffitiException.class)
                .extracting("status").isEqualTo(400);
    }

    @Test
    void returnsUserChats() {
        ChatOptionDto chat = mock(ChatOptionDto.class);
        when(logRepo.findGroupChatsByUserId("1")).thenReturn(List.of(chat));

        assertThat(service.chats("1")).containsExactly(chat);
    }

    private String pngDataUrl() {
        try {
            BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 32, 32);
            graphics.setColor(Color.RED);
            graphics.fillOval(4, 4, 24, 24);
            graphics.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

