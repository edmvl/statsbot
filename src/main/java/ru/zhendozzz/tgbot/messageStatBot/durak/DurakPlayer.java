package ru.zhendozzz.tgbot.messageStatBot.durak;

import java.util.ArrayList;
import java.util.List;

/** Игрок за столом: рука и признаки присутствия. */
public class DurakPlayer {

    public final String id;
    public final String name;
    public final List<DurakCard> hand = new ArrayList<>();
    public boolean connected = true;
    /** Вышел из игры: карт нет, ходы пропускаются. */
    public boolean out;
    /** Покинул стол сам — очков за эту партию не получает. */
    public boolean forfeited;

    public DurakPlayer(String id, String name) {
        this.id = id;
        this.name = name;
    }
}
