package ru.zhendozzz.tgbot.messageStatBot.durak;

import java.util.List;

/**
 * Карта 36-колоды: масть S/H/D/C и достоинство 6..14 (11=J, 12=Q, 13=K, 14=A).
 * Идентификатор для клиента — строка вида {@code 6H}, {@code 10S}, {@code AS}.
 */
public record DurakCard(String suit, int rank) {

    public static final String SPADES = "S";
    public static final String HEARTS = "H";
    public static final String DIAMONDS = "D";
    public static final String CLUBS = "C";
    public static final List<String> SUITS = List.of(SPADES, HEARTS, DIAMONDS, CLUBS);

    public static final int MIN_RANK = 6;
    public static final int MAX_RANK = 14;

    public DurakCard {
        if (!SUITS.contains(suit) || rank < MIN_RANK || rank > MAX_RANK) {
            throw new IllegalArgumentException("Некорректная карта: " + suit + rank);
        }
    }

    public String id() {
        return rankId(rank) + suit;
    }

    /** Бьёт ли эта карта карту {@code other} при козыре {@code trump}. */
    public boolean beats(DurakCard other, String trump) {
        if (suit.equals(other.suit)) {
            return rank > other.rank;
        }
        return suit.equals(trump) && !other.suit.equals(trump);
    }

    public static String rankId(int rank) {
        switch (rank) {
            case 11: return "J";
            case 12: return "Q";
            case 13: return "K";
            case 14: return "A";
            default: return String.valueOf(rank);
        }
    }

    /** Разбирает id вида {@code 6H}, {@code 10S}, {@code AD}. */
    public static DurakCard parse(String id) {
        if (id == null || id.length() < 2) {
            throw new IllegalArgumentException("Некорректная карта: " + id);
        }
        String suit = id.substring(id.length() - 1);
        String rank = id.substring(0, id.length() - 1);
        int value;
        switch (rank) {
            case "J": value = 11; break;
            case "Q": value = 12; break;
            case "K": value = 13; break;
            case "A": value = 14; break;
            default: value = Integer.parseInt(rank);
        }
        return new DurakCard(suit, value);
    }

    @Override
    public String toString() {
        return id();
    }
}
