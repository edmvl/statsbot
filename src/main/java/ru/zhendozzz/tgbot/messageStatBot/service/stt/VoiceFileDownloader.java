package ru.zhendozzz.tgbot.messageStatBot.service.stt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** Скачивает голосовое из Telegram во временный OGG-файл. */
@Component
public class VoiceFileDownloader {

    private static final int MAX_BYTES = 20 * 1024 * 1024;

    private final String token;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public VoiceFileDownloader(@Value("${telegram.bot.token}") String token) {
        this.token = token;
    }

    public Path download(String fileId) throws IOException, InterruptedException {
        if (token == null || token.isBlank()) {
            throw new IOException("Не задан telegram.bot.token");
        }
        String encodedId = URLEncoder.encode(fileId, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.telegram.org/bot" + token + "/getFile?file_id=" + encodedId))
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Telegram getFile: HTTP " + response.statusCode());
        }
        JsonNode root = objectMapper.readTree(response.body());
        String filePath = root.path("result").path("file_path").asText("");
        if (filePath.isBlank()) {
            throw new IOException("Telegram getFile: нет file_path");
        }

        String url = "https://api.telegram.org/file/bot" + token + "/"
                + filePath.replace(" ", "%20");
        HttpRequest fileRequest = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .GET()
                .build();
        HttpResponse<byte[]> fileResponse = httpClient.send(fileRequest, HttpResponse.BodyHandlers.ofByteArray());
        if (fileResponse.statusCode() != 200) {
            throw new IOException("Telegram download: HTTP " + fileResponse.statusCode());
        }
        byte[] bytes = fileResponse.body();
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new IOException("Некорректный размер голосового: " + bytes.length);
        }
        Path temp = Files.createTempFile("stt-voice-", ".ogg");
        Files.write(temp, bytes);
        return temp;
    }
}
