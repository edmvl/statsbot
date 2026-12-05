package ru.zhendozzz.tgbot.messageStatBot.durak;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Стол дурака: игроки, колода, текущая пара карт и чей ход. */
public class DurakRoom {

    public enum Status {
        WAITING, PLAYING, FINISHED
    }

    /** Пара на столе: карта атаки и (опционально) карта, которой её отбили. */
    public static class TablePair {
        public final DurakCard attack;
        public DurakCard defense;

        public TablePair(DurakCard attack) {
            this.attack = attack;
        }
    }

    /** Отправленное в чат приглашение: нужно, чтобы удалить его при старте/закрытии. */
    public static class Invite {
        public final String chatId;
        public final Integer messageId;

        public Invite(String chatId, Integer messageId) {
            this.chatId = chatId;
            this.messageId = messageId;
        }
    }

    public final String id;
    public String name;
    public String creatorId;
    public final int maxPlayers;
    public Status status = Status.WAITING;
    public final List<DurakPlayer> players = new ArrayList<>();
    public final List<DurakCard> deck = new ArrayList<>();
    public final List<TablePair> table = new ArrayList<>();
    public final List<DurakCard> discard = new ArrayList<>();
    public DurakCard trumpCard;
    public String trumpSuit;
    public int attackerIndex = -1;
    public int defenderIndex = -1;
    public String loserId;
    /** Кто из атакующих уже сказал «бито» в текущем коне. */
    public final Set<String> passedAttackers = new LinkedHashSet<>();
    /** Ходящий сказал «бито» — остальные атакующие могут подкидывать. */
    public boolean othersMayAttack;
    /** Очки за партию уже начислены. */
    public boolean scored;
    /** В какие чаты уже отправляли приглашение (чтобы не спамить). */
    public final List<String> invitedChats = new ArrayList<>();
    /** Отправленные приглашения с id сообщений. */
    public final List<Invite> invites = new ArrayList<>();
    public boolean invitesDeleted;
    /** Чат, куда бот сообщит итог партии (первый, куда отправили приглашение). */
    public String resultChatId;
    public boolean resultNotified;
    public final List<String> log = new ArrayList<>();
    public final long createdAt = System.currentTimeMillis();
    public long finishedAt;

    public DurakRoom(String id, String name, String creatorId, int maxPlayers) {
        this.id = id;
        this.name = name;
        this.creatorId = creatorId;
        this.maxPlayers = maxPlayers;
    }

    public DurakPlayer player(String userId) {
        return players.stream().filter(p -> p.id.equals(userId)).findFirst().orElse(null);
    }

    public DurakPlayer attacker() {
        return attackerIndex >= 0 && attackerIndex < players.size() ? players.get(attackerIndex) : null;
    }

    public DurakPlayer defender() {
        return defenderIndex >= 0 && defenderIndex < players.size() ? players.get(defenderIndex) : null;
    }
}
