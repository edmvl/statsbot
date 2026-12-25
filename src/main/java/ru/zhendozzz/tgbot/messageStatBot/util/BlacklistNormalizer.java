package ru.zhendozzz.tgbot.messageStatBot.util;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Нормализация телефонов, номеров машин и поиск ID для чёрного списка. */
public final class BlacklistNormalizer {

    private static final Pattern PHONE_CANDIDATE = Pattern.compile(
            "(?<!\\d)(?:\\+?7|8)?[\\s\\-().]*\\d(?:[\\s\\-().]*\\d){9}(?!\\d)");

    private BlacklistNormalizer() {
    }

    public static String normalizePhone(String value) {
        if (value == null) {
            return "";
        }
        String digits = value.replaceAll("\\D", "");
        if (digits.isEmpty()) {
            return "";
        }
        return digits.length() > 10 ? digits.substring(digits.length() - 10) : digits;
    }

    public static Set<String> extractPhones(String text) {
        Set<String> result = new LinkedHashSet<>();
        if (text == null || text.isBlank()) {
            return result;
        }
        Matcher matcher = PHONE_CANDIDATE.matcher(text);
        while (matcher.find()) {
            String phone = normalizePhone(matcher.group());
            if (phone.length() >= 10) {
                result.add(phone);
            }
        }
        return result;
    }

    public static String normalizeCar(String value) {
        if (value == null) {
            return "";
        }
        String upper = value.toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
        StringBuilder result = new StringBuilder(upper.length());
        for (int i = 0; i < upper.length(); i++) {
            result.append(cyrillicLookalike(upper.charAt(i)));
        }
        return result.toString();
    }

    /** Латинские буквы, которые на номерных знаках выглядят как кириллические. */
    private static char cyrillicLookalike(char c) {
        return switch (c) {
            case 'A' -> 'А';
            case 'B' -> 'В';
            case 'C' -> 'С';
            case 'E' -> 'Е';
            case 'H' -> 'Н';
            case 'K' -> 'К';
            case 'M' -> 'М';
            case 'O' -> 'О';
            case 'P' -> 'Р';
            case 'T' -> 'Т';
            case 'X' -> 'Х';
            case 'Y' -> 'У';
            default -> c;
        };
    }

    public static boolean mentionsId(String text, String id) {
        if (text == null || id == null || id.isBlank()) {
            return false;
        }
        return Pattern.compile("(?<!\\d)" + Pattern.quote(id) + "(?!\\d)")
                .matcher(text)
                .find();
    }
}
