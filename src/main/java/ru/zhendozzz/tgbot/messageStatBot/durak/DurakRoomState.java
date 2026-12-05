package ru.zhendozzz.tgbot.messageStatBot.durak;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Сериализуемое состояние стола дурака: сохраняется в {@code durak_room.state}
 * и восстанавливается после рестарта приложения.
 */
public record DurakRoomState(
        String id,
        String name,
        String creatorId,
        int maxPlayers,
        String status,
        List<PlayerState> players,
        List<String> deck,
        List<PairState> table,
        List<String> discard,
        String trumpCard,
        String trumpSuit,
        int attackerIndex,
        int defenderIndex,
        String loserId,
        List<String> passedAttackers,
        boolean othersMayAttack,
        boolean scored,
        List<String> invitedChats,
        List<InviteState> invites,
        boolean invitesDeleted,
        String resultChatId,
        boolean resultNotified,
        List<String> log,
        long createdAt,
        long finishedAt
) {

    public static DurakRoomState from(DurakRoom room) {
        return new DurakRoomState(
                room.id,
                room.name,
                room.creatorId,
                room.maxPlayers,
                room.status.name(),
                room.players.stream().map(PlayerState::from).collect(Collectors.toList()),
                ids(room.deck),
                room.table.stream().map(PairState::from).collect(Collectors.toList()),
                ids(room.discard),
                Objects.isNull(room.trumpCard) ? null : room.trumpCard.id(),
                room.trumpSuit,
                room.attackerIndex,
                room.defenderIndex,
                room.loserId,
                new ArrayList<>(room.passedAttackers),
                room.othersMayAttack,
                room.scored,
                new ArrayList<>(room.invitedChats),
                room.invites.stream().map(InviteState::from).collect(Collectors.toList()),
                room.invitesDeleted,
                room.resultChatId,
                room.resultNotified,
                new ArrayList<>(room.log),
                room.createdAt,
                room.finishedAt
        );
    }

    public DurakRoom toRoom() {
        DurakRoom room = new DurakRoom(id, name, creatorId, maxPlayers);
        room.status = DurakRoom.Status.valueOf(status);
        room.createdAt = createdAt;
        room.finishedAt = finishedAt;
        room.loserId = loserId;
        room.attackerIndex = attackerIndex;
        room.defenderIndex = defenderIndex;
        room.trumpCard = Objects.isNull(trumpCard) ? null : DurakCard.parse(trumpCard);
        room.trumpSuit = trumpSuit;
        room.othersMayAttack = othersMayAttack;
        room.scored = scored;
        room.invitesDeleted = invitesDeleted;
        room.resultChatId = resultChatId;
        room.resultNotified = resultNotified;

        safe(players).stream().map(PlayerState::toPlayer).forEach(room.players::add);
        room.deck.addAll(parseCards(deck));
        safe(table).stream().map(PairState::toPair).forEach(room.table::add);
        room.discard.addAll(parseCards(discard));
        room.passedAttackers.addAll(safe(passedAttackers));
        room.invitedChats.addAll(safe(invitedChats));
        safe(invites).stream().map(InviteState::toInvite).forEach(room.invites::add);
        room.log.addAll(safe(log));
        return room;
    }

    private static List<String> ids(List<DurakCard> cards) {
        return safe(cards).stream().map(DurakCard::id).collect(Collectors.toList());
    }

    private static List<DurakCard> parseCards(List<String> ids) {
        return safe(ids).stream().map(DurakCard::parse).collect(Collectors.toList());
    }

    private static <T> List<T> safe(List<T> list) {
        return Objects.isNull(list) ? List.of() : list;
    }

    public record PlayerState(
            String id,
            String name,
            List<String> hand,
            boolean connected,
            boolean out,
            boolean forfeited
    ) {

        public static PlayerState from(DurakPlayer player) {
            return new PlayerState(
                    player.id,
                    player.name,
                    player.hand.stream().map(DurakCard::id).collect(Collectors.toList()),
                    player.connected,
                    player.out,
                    player.forfeited
            );
        }

        public DurakPlayer toPlayer() {
            DurakPlayer player = new DurakPlayer(id, name);
            player.connected = connected;
            player.out = out;
            player.forfeited = forfeited;
            player.hand.addAll(parseCards(hand));
            return player;
        }
    }

    public record PairState(String attack, String defense) {

        public static PairState from(DurakRoom.TablePair pair) {
            return new PairState(
                    pair.attack.id(),
                    Objects.isNull(pair.defense) ? null : pair.defense.id()
            );
        }

        public DurakRoom.TablePair toPair() {
            DurakRoom.TablePair pair = new DurakRoom.TablePair(DurakCard.parse(attack));
            pair.defense = Objects.isNull(defense) ? null : DurakCard.parse(defense);
            return pair;
        }
    }

    public record InviteState(String chatId, Integer messageId) {

        public static InviteState from(DurakRoom.Invite invite) {
            return new InviteState(invite.chatId, invite.messageId);
        }

        public DurakRoom.Invite toInvite() {
            return new DurakRoom.Invite(chatId, messageId);
        }
    }
}
