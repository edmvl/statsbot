package ru.zhendozzz.tgbot.messageStatBot.service.stt;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import ru.zhendozzz.tgbot.messageStatBot.config.SttProperties;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SttClientTest {

    @Test
    void sendsMultipartWithTokenAndReadsText() throws Exception {
        AtomicReference<String> token = new AtomicReference<>();
        AtomicReference<byte[]> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/transcribe", exchange -> {
            token.set(exchange.getRequestHeaders().getFirst("X-STT-Token"));
            requestBody.set(exchange.getRequestBody().readAllBytes());
            byte[] response = "{\"text\":\"привет как дела\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            SttProperties properties = new SttProperties();
            properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            properties.setToken("secret-token");
            Path audio = Files.createTempFile("stt-test-", ".ogg");
            Files.write(audio, new byte[]{1, 2, 3, 4});

            String text = new SttClient(properties).transcribe(audio);

            assertThat(text).isEqualTo("привет как дела");
            assertThat(token.get()).isEqualTo("secret-token");
            assertThat(new String(requestBody.get(), StandardCharsets.ISO_8859_1))
                    .contains("name=\"file\"")
                    .contains("voice.ogg");
            Files.deleteIfExists(audio);
        } finally {
            server.stop(0);
        }
    }
}
