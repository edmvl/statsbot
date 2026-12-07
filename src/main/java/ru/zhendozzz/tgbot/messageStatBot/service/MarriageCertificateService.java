package ru.zhendozzz.tgbot.messageStatBot.service;

import org.springframework.stereotype.Service;
import ru.zhendozzz.tgbot.messageStatBot.entity.Marriage;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.QuadCurve2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;

/**
 * Рисует свидетельство о браке в формате A4 (1240×1754, как 150 dpi для печати).
 * Стиль — светлый бланк с двойной рамкой, золотыми завитками, кольцами и печатью.
 */
@Service
public class MarriageCertificateService {

    private static final int WIDTH = 1240;
    private static final int HEIGHT = 1754;

    private static final Color PAPER_TOP = new Color(255, 252, 243);
    private static final Color PAPER_BOTTOM = new Color(243, 232, 210);
    private static final Color BURGUNDY = new Color(116, 27, 40);
    private static final Color GOLD = new Color(181, 139, 57);
    private static final Color LIGHT_GOLD = new Color(224, 202, 156);
    private static final Color INK = new Color(67, 48, 39);
    private static final Color MUTED = new Color(120, 98, 82);

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd MMMM yyyy 'г.'", Locale.forLanguageTag("ru"));

    public byte[] render(Marriage marriage, String chatName) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            drawPaper(g);
            drawBorder(g);
            drawCornerFlourishes(g);
            drawRings(g);
            drawHeader(g);

            String firstName = spouseName(marriage.getUser1Name(), marriage.getUser1Username(), marriage.getUser1Id());
            String secondName = spouseName(marriage.getUser2Name(), marriage.getUser2Username(), marriage.getUser2Id());
            drawCenteredFitted(g, firstName, 580, 900, 58, Font.BOLD, 32, INK);
            drawHandle(g, marriage.getUser1Username(), 637);
            g.setFont(new Font("Serif", Font.ITALIC, 46));
            g.setColor(GOLD);
            drawCentered(g, "и", 715);
            drawCenteredFitted(g, secondName, 795, 900, 58, Font.BOLD, 32, INK);
            drawHandle(g, marriage.getUser2Username(), 852);

            drawDivider(g, 910);
            drawDate(g, marriage.getMarriedAt());
            drawChatLine(g, chatName);

            drawSignatureLines(g);
            drawSeal(g);
            drawNumber(g, marriage.getId());

            return toPng(image);
        } finally {
            g.dispose();
        }
    }

    private void drawPaper(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, PAPER_TOP, 0, HEIGHT, PAPER_BOTTOM));
        g.fillRect(0, 0, WIDTH, HEIGHT);

        // Едва заметная «гильошная» сетка — как на защищённых бланках.
        g.setColor(new Color(GOLD.getRed(), GOLD.getGreen(), GOLD.getBlue(), 18));
        g.setStroke(new BasicStroke(1f));
        Random random = new Random(20261207L);
        for (int i = 0; i < 26; i++) {
            int y = 120 + i * 58;
            Path2D wave = new Path2D.Double();
            for (int x = 100; x <= WIDTH - 100; x += 12) {
                double yy = y + Math.sin(x / 46.0 + i) * 8;
                if (x == 100) {
                    wave.moveTo(x, yy);
                } else {
                    wave.lineTo(x, yy);
                }
            }
            g.draw(wave);
        }
        // Лёгкие «волокна» бумаги.
        g.setColor(new Color(120, 90, 60, 12));
        for (int i = 0; i < 220; i++) {
            int x = 90 + random.nextInt(WIDTH - 180);
            int y = 90 + random.nextInt(HEIGHT - 180);
            g.drawLine(x, y, x + 20 + random.nextInt(70), y);
        }
    }

    private void drawBorder(Graphics2D g) {
        g.setStroke(new BasicStroke(7f));
        g.setColor(BURGUNDY);
        g.drawRoundRect(58, 58, WIDTH - 116, HEIGHT - 116, 18, 18);

        g.setStroke(new BasicStroke(2f));
        g.setColor(GOLD);
        g.drawRoundRect(78, 78, WIDTH - 156, HEIGHT - 156, 12, 12);
        g.setStroke(new BasicStroke(1f));
        g.setColor(LIGHT_GOLD);
        g.drawRoundRect(90, 90, WIDTH - 180, HEIGHT - 180, 8, 8);
    }

    private void drawCornerFlourishes(Graphics2D g) {
        drawCorner(g, 108, 108, 1, 1);
        drawCorner(g, WIDTH - 108, 108, -1, 1);
        drawCorner(g, 108, HEIGHT - 108, 1, -1);
        drawCorner(g, WIDTH - 108, HEIGHT - 108, -1, -1);
    }

    private void drawCorner(Graphics2D g, int x, int y, int sx, int sy) {
        Graphics2D c = (Graphics2D) g.create();
        try {
            c.translate(x, y);
            c.scale(sx, sy);
            c.setColor(LIGHT_GOLD);
            c.setStroke(new BasicStroke(3f));
            Path2D path = new Path2D.Double();
            path.moveTo(0, 134);
            path.curveTo(0, 58, 58, 0, 134, 0);
            c.draw(path);
            c.setColor(GOLD);
            c.setStroke(new BasicStroke(1.5f));
            c.draw(new QuadCurve2D.Double(0, 96, 32, 32, 96, 0));
            c.draw(new QuadCurve2D.Double(14, 128, 14, 14, 128, 14));
            c.setColor(BURGUNDY);
            c.fill(new Ellipse2D.Double(20, 20, 7, 7));
        } finally {
            c.dispose();
        }
    }

    private void drawRings(Graphics2D g) {
        int cy = 206;
        g.setStroke(new BasicStroke(9f));
        g.setColor(GOLD);
        g.draw(new Ellipse2D.Double(535, cy - 50, 100, 100));
        g.draw(new Ellipse2D.Double(605, cy - 50, 100, 100));
        g.setStroke(new BasicStroke(2f));
        g.setColor(BURGUNDY);
        g.draw(new Ellipse2D.Double(548, cy - 37, 74, 74));
        g.draw(new Ellipse2D.Double(618, cy - 37, 74, 74));

        Path2D heart = new Path2D.Double();
        heart.moveTo(620, cy - 58);
        heart.curveTo(600, cy - 82, 576, cy - 60, 598, cy - 38);
        heart.lineTo(620, cy - 22);
        heart.lineTo(642, cy - 38);
        heart.curveTo(664, cy - 60, 640, cy - 82, 620, cy - 58);
        g.setColor(BURGUNDY);
        g.fill(heart);
    }

    private void drawHeader(Graphics2D g) {
        g.setColor(BURGUNDY);
        drawSpacedCentered(g, "СВИДЕТЕЛЬСТВО О БРАКЕ", WIDTH / 2, 360, 980, 66);
        g.setColor(GOLD);
        g.setFont(new Font("Serif", Font.ITALIC, 34));
        drawCentered(g, "о заключении брака", 416);
        drawDivider(g, 470);
    }

    private void drawDate(Graphics2D g, LocalDateTime marriedAt) {
        String value = (Objects.isNull(marriedAt) ? LocalDateTime.now() : marriedAt).format(DATE_FORMAT);
        g.setColor(GOLD);
        g.setFont(new Font("SansSerif", Font.PLAIN, 19));
        drawSpacedCentered(g, "ДАТА ЗАКЛЮЧЕНИЯ БРАКА", WIDTH / 2, 985, 700, 19);
        g.setColor(INK);
        drawCenteredFitted(g, value, 1048, 780, 42, Font.PLAIN, 28, INK);
    }

    private void drawChatLine(Graphics2D g, String chatName) {
        if (Objects.isNull(chatName) || chatName.isBlank()) {
            return;
        }
        g.setColor(MUTED);
        drawCenteredFitted(g, "Чат: «" + chatName + "»", 1128, 760, 24, Font.ITALIC, 18, MUTED);
    }

    private void drawDivider(Graphics2D g, int y) {
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(1.6f));
        g.drawLine(300, y, 535, y);
        g.drawLine(705, y, 940, y);
        Path2D diamond = new Path2D.Double();
        diamond.moveTo(WIDTH / 2.0, y - 12);
        diamond.lineTo(WIDTH / 2.0 + 12, y);
        diamond.lineTo(WIDTH / 2.0, y + 12);
        diamond.lineTo(WIDTH / 2.0 - 12, y);
        diamond.closePath();
        g.setColor(BURGUNDY);
        g.fill(diamond);
    }

    private void drawHandle(Graphics2D g, String username, int y) {
        if (Objects.isNull(username) || username.isBlank()) {
            return;
        }
        g.setColor(MUTED);
        drawCenteredFitted(g, "@" + username, y, 620, 28, Font.PLAIN, 18, MUTED);
    }

    private void drawSignatureLines(Graphics2D g) {
        g.setColor(new Color(120, 98, 82, 180));
        g.setStroke(new BasicStroke(1.4f));
        g.drawLine(170, 1292, 470, 1292);
        g.drawLine(770, 1292, 1070, 1292);
        g.setFont(new Font("SansSerif", Font.PLAIN, 16));
        g.setColor(MUTED);
        drawCenteredAt(g, "подпись", 320, 1320);
        drawCenteredAt(g, "подпись", 920, 1320);
    }

    private void drawSeal(Graphics2D g) {
        Graphics2D s = (Graphics2D) g.create();
        try {
            s.translate(995, 1488);
            s.rotate(-0.14);
            Color stamp = new Color(132, 32, 47, 205);
            s.setColor(stamp);
            s.setStroke(new BasicStroke(5f));
            s.draw(new Ellipse2D.Double(-88, -88, 176, 176));
            s.setStroke(new BasicStroke(2f));
            s.draw(new Ellipse2D.Double(-72, -72, 144, 144));
            for (int i = 0; i < 24; i++) {
                double angle = Math.PI * 2 * i / 24;
                int x = (int) Math.round(Math.cos(angle) * 80);
                int y = (int) Math.round(Math.sin(angle) * 80);
                s.fillOval(x - 2, y - 2, 4, 4);
            }
            Path2D heart = new Path2D.Double();
            heart.moveTo(0, -22);
            heart.curveTo(-22, -50, -54, -20, -22, 2);
            heart.lineTo(0, 22);
            heart.lineTo(22, 2);
            heart.curveTo(54, -20, 22, -50, 0, -22);
            s.fill(heart);
            s.setFont(new Font("Serif", Font.BOLD, 21));
            s.drawString("СЧАСТЬЯ", -41, 49);
        } finally {
            s.dispose();
        }
    }

    private void drawNumber(Graphics2D g, Long id) {
        g.setColor(MUTED);
        g.setFont(new Font("Serif", Font.PLAIN, 21));
        String value = Objects.isNull(id) ? "№ ______" : String.format("№ %06d", id);
        int right = WIDTH - 210;
        int x = right - g.getFontMetrics().stringWidth(value);
        g.drawString(value, x, 132);
    }

    // ------------------------------------------------------------------ текст

    private String spouseName(String name, String username, String id) {
        String value = Objects.toString(name, "").trim();
        if (!value.isEmpty()) {
            return value;
        }
        if (Objects.nonNull(username) && !username.isBlank()) {
            return "@" + username;
        }
        return Objects.toString(id, "участник");
    }

    private void drawCentered(Graphics2D g, String text, int baselineY) {
        FontMetrics metrics = g.getFontMetrics();
        int x = (WIDTH - metrics.stringWidth(text)) / 2;
        g.drawString(text, x, baselineY);
    }

    private void drawCenteredAt(Graphics2D g, String text, int centerX, int baselineY) {
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(text, centerX - metrics.stringWidth(text) / 2, baselineY);
    }

    private void drawCenteredFitted(Graphics2D g, String text, int baselineY, int maxWidth,
                                    int baseSize, int style, int minSize, Color color) {
        Font font = fitFont(g, text, style, baseSize, minSize, maxWidth);
        g.setFont(font);
        g.setColor(color);
        String value = ellipsize(g.getFontMetrics(font), text, maxWidth);
        int x = (WIDTH - g.getFontMetrics(font).stringWidth(value)) / 2;
        g.drawString(value, x, baselineY);
    }

    private Font fitFont(Graphics2D g, String text, int style, int baseSize, int minSize, int maxWidth) {
        int size = baseSize;
        while (size > minSize) {
            Font font = new Font("Serif", style, size);
            if (g.getFontMetrics(font).stringWidth(text) <= maxWidth) {
                return font;
            }
            size -= 2;
        }
        return new Font("Serif", style, minSize);
    }

    private String ellipsize(FontMetrics metrics, String text, int maxWidth) {
        if (metrics.stringWidth(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int end = text.length();
        while (end > 1 && metrics.stringWidth(text.substring(0, end) + ellipsis) > maxWidth) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }

    private void drawSpacedCentered(Graphics2D g, String text, int centerX, int baselineY,
                                    int maxWidth, int baseSize) {
        int spacing = Math.max(3, baseSize / 12);
        int size = baseSize;
        Font font = new Font("Serif", Font.BOLD, size);
        while (size > 30 && spacedWidth(g.getFontMetrics(font), text, spacing) > maxWidth) {
            size -= 2;
            font = new Font("Serif", Font.BOLD, size);
        }
        g.setFont(font);
        FontMetrics metrics = g.getFontMetrics();
        int total = spacedWidth(metrics, text, spacing);
        int x = centerX - total / 2;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            g.drawString(ch, x, baselineY);
            x += metrics.stringWidth(ch) + spacing;
        }
    }

    private int spacedWidth(FontMetrics metrics, String text, int spacing) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += metrics.stringWidth(String.valueOf(text.charAt(i)));
            if (i < text.length() - 1) {
                width += spacing;
            }
        }
        return width;
    }

    private byte[] toPng(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось создать свидетельство о браке", e);
        }
    }
}
