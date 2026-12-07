package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import ru.zhendozzz.tgbot.messageStatBot.entity.Marriage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class MarriageCertificateServiceTest {

    private final MarriageCertificateService service = new MarriageCertificateService();

    @Test
    void rendersA4Certificate() throws Exception {
        Marriage marriage = marriage("Иван Петров", "ivan", "Пётр Сидоров", "petr");

        byte[] png = service.render(marriage, "Урмарский помощник");

        assertThat(png.length).isGreaterThan(10_000);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(1240);
        assertThat(image.getHeight()).isEqualTo(1754);
    }

    @Test
    void longNamesStillFit() throws Exception {
        Marriage marriage = marriage(
                "Очень Длинное Имя Пользователя Которое Надо Аккуратно Вписать",
                "very_long_username",
                "Второе Тоже Очень Длинное Имя Для Проверки",
                "second_long_username");

        byte[] png = service.render(marriage, "Очень длинное название чата для проверки");

        assertThat(png.length).isGreaterThan(10_000);
    }

    private Marriage marriage(String first, String firstUsername, String second, String secondUsername) {
        Marriage marriage = new Marriage();
        marriage.setId(12L);
        marriage.setUser1Name(first);
        marriage.setUser1Username(firstUsername);
        marriage.setUser2Name(second);
        marriage.setUser2Username(secondUsername);
        marriage.setMarriedAt(LocalDateTime.of(2026, 12, 7, 19, 30));
        marriage.setChatId("-1001234567890");
        return marriage;
    }
}
