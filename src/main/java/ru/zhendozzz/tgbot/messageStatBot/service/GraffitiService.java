package ru.zhendozzz.tgbot.messageStatBot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatOptionDto;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Приём рисунка из Mini App и отправка его в Telegram как изображения.
 *
 * <p>Картинку перерисовываем через ImageIO в новый PNG: так отбрасываем лишние
 * метаданные и не доверяем MIME/размеру с клиента.</p>
 */
@Slf4j
@Service
public class GraffitiService {

    private static final String DATA_URL_PREFIX = "data:image/png;base64,";
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_DIMENSION = 2000;
    private static final int MIN_DIMENSION = 16;
    private static final Set<String> CHAT_MEMBER_STATUSES = Set.of("member", "administrator", "creator");

    private final LogRepo logRepo;
    private final MessageExecutor messageExecutor;

    @Value("${telegram.bot.username}")
    private String botUsername;

    public GraffitiService(LogRepo logRepo, MessageExecutor messageExecutor) {
        this.logRepo = logRepo;
        this.messageExecutor = messageExecutor;
    }

    /** Чаты, куда пользователь может отправить рисунок: группы, где он писал, + ЛС. */
    public List<ChatOptionDto> chats(String userId) {
        if (Objects.isNull(userId) || userId.isBlank()) {
            return List.of();
        }
        try {
            return logRepo.findGroupChatsByUserId(userId);
        } catch (Exception e) {
            log.warn("graffiti: не удалось загрузить чаты: {}", e.getMessage());
            return List.of();
        }
    }

    /** Название чата для подписи «куда отправится»; для ЛС — понятная подпись. */
    public String chatName(String chatId) {
        if (Objects.isNull(chatId) || chatId.isBlank() || "dm".equalsIgnoreCase(chatId)) {
            return "В личные сообщения";
        }
        try {
            String name = logRepo.findChatNameByChatId(chatId);
            return Objects.isNull(name) || name.isBlank() ? chatId : name;
        } catch (Exception e) {
            log.warn("graffiti: не удалось получить имя чата {}: {}", chatId, e.getMessage());
            return chatId;
        }
    }

    /**
     * @param imageData    data URL PNG из canvas
     * @param launchChatId чат, из которого запущен Mini App: id группы, {@code dm} или пусто
     */
    public void send(String imageData, String launchChatId, Long userId) {
        send(imageData, launchChatId, userId, null);
    }

    public void send(String imageData, String launchChatId, Long userId, String fallbackAuthor) {
        if (Objects.isNull(userId)) {
            throw new GraffitiException(401, "Нужен вход через Telegram");
        }
        BufferedImage image = decode(imageData);
        String target = resolveTarget(launchChatId, userId);
        Path temp = null;
        try {
            temp = Files.createTempFile("graffiti-", ".png");
            if (!ImageIO.write(image, "png", temp.toFile())) {
                throw new GraffitiException(500, "Не удалось сохранить рисунок");
            }
            String ids = messageExecutor.sendMediaFiles(
                    target, caption(userId, fallbackAuthor), List.of(temp.toFile()), drawButton(target));
            if (Objects.isNull(ids) || ids.isBlank()) {
                throw new GraffitiException(502, "Не удалось отправить рисунок");
            }
        } catch (IOException e) {
            log.warn("graffiti: ошибка временного файла: {}", e.getMessage());
            throw new GraffitiException(500, "Не удалось подготовить рисунок");
        } finally {
            if (Objects.nonNull(temp)) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException e) {
                    log.warn("graffiti: не удалось удалить временный файл: {}", e.getMessage());
                }
            }
        }
    }

    private BufferedImage decode(String imageData) {
        if (Objects.isNull(imageData) || !imageData.startsWith(DATA_URL_PREFIX)) {
            throw new GraffitiException(400, "Некорректный формат рисунка");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(imageData.substring(DATA_URL_PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new GraffitiException(400, "Некорректный рисунок");
        }
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new GraffitiException(413, "Рисунок слишком большой");
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (Objects.isNull(image)
                    || image.getWidth() < MIN_DIMENSION || image.getHeight() < MIN_DIMENSION
                    || image.getWidth() > MAX_DIMENSION || image.getHeight() > MAX_DIMENSION) {
                throw new GraffitiException(400, "Некорректный размер рисунка");
            }
            return image;
        } catch (IOException e) {
            throw new GraffitiException(400, "Не удалось прочитать рисунок");
        }
    }

    private String caption(Long userId, String fallbackAuthor) {
        String author = authorName(userId, fallbackAuthor);
        return author.isEmpty() ? "🎨 Граффити" : "🎨 Граффити от " + author;
    }

    private String authorName(Long userId, String fallbackAuthor) {
        try {
            String fromDb = logRepo.findUserNameByUserId(String.valueOf(userId)).stream()
                    .filter(Objects::nonNull)
                    .map(this::cleanName)
                    .filter(name -> !name.isEmpty())
                    .findFirst()
                    .orElse("");
            if (!fromDb.isEmpty()) {
                return fromDb;
            }
        } catch (Exception e) {
            log.warn("graffiti: не удалось получить имя автора {}: {}", userId, e.getMessage());
        }
        return cleanName(Objects.toString(fallbackAuthor, ""));
    }

    private String cleanName(String value) {
        String name = Objects.toString(value, "").replaceAll("\\s+", " ").trim();
        return name.length() > 200 ? name.substring(0, 200) : name;
    }

    private String resolveTarget(String launchChatId, Long userId) {
        String requested = Objects.toString(launchChatId, "").trim();
        if (requested.isEmpty() || "dm".equalsIgnoreCase(requested)) {
            return String.valueOf(userId);
        }
        if (!requested.startsWith("-")) {
            throw new GraffitiException(400, "Граффити можно отправить только в чат запуска");
        }
        String status;
        try {
            status = messageExecutor.getUserStatusInChat(requested, String.valueOf(userId));
        } catch (Exception e) {
            log.warn("graffiti: не удалось проверить участие в чате {}: {}", requested, e.getMessage());
            throw new GraffitiException(502, "Не удалось проверить чат");
        }
        if (Objects.isNull(status) || !CHAT_MEMBER_STATUSES.contains(status)) {
            throw new GraffitiException(403, "Вы не состоите в этом чате");
        }
        return requested;
    }

    /** Кнопка под отправленной картинкой: снова открыть граффити в том же чате. */
    private InlineKeyboardMarkup drawButton(String target) {
        String launch = target.startsWith("-") ? target : "dm";
        String start = "graffiti_" + launch;
        String url = "https://t.me/" + botName() + "?startapp=" + start;
        InlineKeyboardButton button = new InlineKeyboardButton();
        button.setText("Нарисовать свое граффити");
        button.setUrl(url);
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        markup.setKeyboard(List.of(List.of(button)));
        return markup;
    }

    private String botName() {
        return Objects.toString(botUsername, "").replace("@", "");
    }

    public static class GraffitiException extends RuntimeException {
        private final int status;

        public GraffitiException(int status, String message) {
            super(message);
            this.status = status;
        }

        public int getStatus() {
            return status;
        }
    }
}
