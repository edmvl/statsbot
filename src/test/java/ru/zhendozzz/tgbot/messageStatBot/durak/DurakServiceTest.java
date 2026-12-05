package ru.zhendozzz.tgbot.messageStatBot.durak;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DurakServiceTest {

    private final DurakService service = new DurakService();

    @Test
    void lobbyShowsPlayingRoomsAndOnlinePlayers() {
        DurakRoom room = room(2);
        room.players.get(0).connected = true;
        room.players.get(1).connected = false;

        List<Map<String, Object>> playing = (List<Map<String, Object>>) service.lobby().get("playing");

        assertThat(playing).hasSize(1);
        assertThat(playing.get(0).get("id")).isEqualTo(room.id);
        assertThat(playing.get(0).get("online")).isEqualTo(1L);
        assertThat((List<?>) playing.get(0).get("players")).hasSize(2);
    }

    @Test
    void cardBeatsHigherSameSuitAndTrump() {
        DurakCard sixHearts = new DurakCard("H", 6);
        DurakCard sevenHearts = new DurakCard("H", 7);

        assertThat(sevenHearts.beats(sixHearts, "S")).isTrue();
        assertThat(sixHearts.beats(sevenHearts, "S")).isFalse();
        assertThat(new DurakCard("S", 6).beats(sevenHearts, "S")).isTrue();
        assertThat(sevenHearts.beats(new DurakCard("S", 6), "S")).isFalse();
    }

    @Test
    void dealGivesSixCardsAndTrump() {
        DurakRoom room = room(2);

        assertThat(room.status).isEqualTo(DurakRoom.Status.PLAYING);
        assertThat(room.players).allSatisfy(player -> assertThat(player.hand).hasSize(6));
        assertThat(room.deck).hasSize(24);
        assertThat(room.trumpCard).isNotNull();
        assertThat(room.trumpSuit).isEqualTo(room.trumpCard.suit());
        assertThat(room.attackerIndex).isBetween(0, 1);
        assertThat(room.defenderIndex).isBetween(0, 1).isNotEqualTo(room.attackerIndex);
    }

    @Test
    void fivePlayersLeaveSixCardsInDeck() {
        DurakRoom room = service.create("u1", "A", "test", 5);
        service.join(room.id, "u2", "B");
        service.join(room.id, "u3", "C");
        service.join(room.id, "u4", "D");
        service.join(room.id, "u5", "E");
        service.start(room.id, "u1");

        assertThat(room.players).allSatisfy(player -> assertThat(player.hand).hasSize(6));
        assertThat(room.deck).hasSize(6);
    }

    @Test
    void attackDefendAndPassMovesTurnToDefender() {
        DurakRoom room = room(2);
        prepare(room, "H",
                List.of(card("H", 6), card("C", 9)),
                List.of(card("H", 8), card("D", 9)));

        service.attack(room.id, "u1", "6H");
        service.defend(room.id, "u2", 0, "8H");
        service.pass(room.id, "u1");

        assertThat(room.table).isEmpty();
        assertThat(room.discard).hasSize(2);
        assertThat(room.players.get(0).hand).extracting(DurakCard::id).containsExactly("9C");
        assertThat(room.players.get(1).hand).extracting(DurakCard::id).containsExactly("9D");
        assertThat(room.attackerIndex).isEqualTo(1);
        assertThat(room.defenderIndex).isEqualTo(0);
    }

    @Test
    void defenderTakesCardsAndNextAttackerIsAfterHim() {
        DurakRoom room = room(2);
        prepare(room, "H",
                List.of(card("H", 6), card("C", 9)),
                List.of(card("H", 8), card("D", 9)));

        service.attack(room.id, "u1", "6H");
        service.take(room.id, "u2");

        assertThat(room.table).isEmpty();
        assertThat(room.players.get(0).hand).extracting(DurakCard::id).containsExactly("9C");
        assertThat(room.players.get(1).hand).extracting(DurakCard::id)
                .containsExactly("8H", "9D", "6H");
        assertThat(room.attackerIndex).isEqualTo(0);
        assertThat(room.defenderIndex).isEqualTo(1);
    }

    @Test
    void otherPlayerCanThrowInOnlyAfterMainSaysBito() {
        DurakRoom room = threePlayers();
        prepare(room, "S",
                List.of(card("H", 6), card("C", 9)),
                List.of(card("H", 8), card("D", 9)),
                List.of(card("S", 6)));
        service.attack(room.id, "u1", "6H");

        assertThat(service.legalAttack(room, room.player("u3"))).isEmpty();
        assertThatThrownBy(() -> service.attack(room.id, "u3", "6S"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Сначала ходит");

        service.defend(room.id, "u2", 0, "8H");
        service.pass(room.id, "u1");

        assertThat(service.legalAttack(room, room.player("u3")))
                .extracting(DurakCard::id).containsExactly("6S");
        service.attack(room.id, "u3", "6S");

        assertThat(room.table).hasSize(2);
    }

    @Test
    void mainAttackerCannotThrowAfterBitoBeforeOthersAct() {
        DurakRoom room = threePlayers();
        prepare(room, "S",
                List.of(card("H", 6), card("C", 6)),
                List.of(card("H", 8), card("S", 9), card("D", 9)),
                List.of(card("S", 6)));
        service.attack(room.id, "u1", "6H");
        service.defend(room.id, "u2", 0, "8H");
        service.pass(room.id, "u1");

        assertThat(service.legalAttack(room, room.player("u1"))).isEmpty();
        assertThatThrownBy(() -> service.attack(room.id, "u1", "6C"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("бито");

        service.attack(room.id, "u3", "6S");

        assertThat(service.legalAttack(room, room.player("u1")))
                .extracting(DurakCard::id).containsExactly("6C");
    }

    @Test
    void mainAttackerCanThrowAgainAfterOthersThrow() {
        DurakRoom room = threePlayers();
        prepare(room, "H",
                List.of(card("H", 6), card("C", 6)),
                List.of(card("H", 8), card("S", 7), card("D", 9)),
                List.of(card("S", 6)));
        service.attack(room.id, "u1", "6H");
        service.defend(room.id, "u2", 0, "8H");
        service.pass(room.id, "u1");

        assertThat(room.passedAttackers).contains("u1");

        service.attack(room.id, "u3", "6S");

        assertThat(room.passedAttackers).doesNotContain("u1");
        assertThat(service.legalAttack(room, room.player("u1")))
                .extracting(DurakCard::id).containsExactly("6C");

        service.defend(room.id, "u2", 1, "7S");
        service.attack(room.id, "u1", "6C");

        assertThat(room.table).hasSize(3);
    }

    @Test
    void passedOtherAttackersStayPassedWhenMainThrowsAgain() {
        DurakRoom room = room(4);
        prepare(room, "S",
                List.of(card("H", 6), card("H", 7)),
                List.of(card("H", 8), card("D", 7), card("C", 9)),
                List.of(card("S", 6)));
        room.players.get(3).hand.add(card("D", 6));

        service.attack(room.id, "u1", "6H");
        service.defend(room.id, "u2", 0, "8H");
        service.pass(room.id, "u1");
        service.pass(room.id, "u3");
        service.attack(room.id, "u4", "6D");
        service.defend(room.id, "u2", 1, "7D");

        assertThat(room.passedAttackers).contains("u3");
        assertThat(room.passedAttackers).doesNotContain("u1");
        assertThat(service.legalAttack(room, room.player("u1")))
                .extracting(DurakCard::id).containsExactly("7H");

        service.attack(room.id, "u1", "7H");

        assertThat(room.table).hasSize(3);
        assertThat(room.passedAttackers).contains("u3");
    }

    @Test
    void cannotThrowInWhenDefenderHasNoCards() {
        DurakRoom room = room(2);
        prepare(room, "H",
                List.of(card("H", 6), card("C", 6)),
                List.of());
        service.attack(room.id, "u1", "6H");

        assertThat(service.legalAttack(room, room.player("u1"))).isEmpty();
        assertThatThrownBy(() -> service.attack(room.id, "u1", "6C"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ходить нельзя");
    }

    @Test
    void throwInLimitedByUncoveredCardsInDefenderHand() {
        DurakRoom room = room(2);
        prepare(room, "H",
                List.of(card("H", 6), card("C", 6)),
                List.of(card("H", 8), card("S", 9)));
        service.attack(room.id, "u1", "6H");
        service.defend(room.id, "u2", 0, "8H");

        // У защищающегося осталась одна карта — можно подкинуть ещё одну.
        assertThat(service.legalAttack(room, room.player("u1")))
                .extracting(DurakCard::id).containsExactly("6C");
        service.attack(room.id, "u1", "6C");

        // Теперь незакрытых атак столько же, сколько карт в руке, — больше нельзя.
        assertThat(service.legalAttack(room, room.player("u1"))).isEmpty();
    }

    @Test
    void drawBringsHandsUpToSixButNeverOver() {
        DurakRoom room = threePlayers();
        prepare(room, "S",
                List.of(card("H", 6), card("C", 9)),
                List.of(card("H", 8), card("D", 9)),
                List.of(card("H", 6)));
        room.deck.addAll(List.of(
                card("D", 6), card("D", 7), card("D", 8), card("D", 10),
                card("C", 6), card("C", 7), card("C", 8), card("C", 10),
                card("S", 9), card("S", 10)));
        service.attack(room.id, "u1", "6H");
        service.defend(room.id, "u2", 0, "8H");
        service.pass(room.id, "u1");
        service.pass(room.id, "u3");

        assertThat(room.deck).isEmpty();
        assertThat(room.players).allSatisfy(player ->
                assertThat(player.hand.size()).isLessThanOrEqualTo(6));
        assertThat(room.players.get(0).hand).hasSize(6);
    }

    @Test
    void onlyDefenderWhoTookCardsCanHaveMoreThanSix() {
        DurakRoom room = room(2);
        prepare(room, "H",
                List.of(card("H", 6)),
                List.of(card("H", 8), card("D", 7), card("C", 7),
                        card("S", 7), card("D", 8), card("C", 8)));
        room.deck.addAll(List.of(
                card("S", 9), card("S", 10), card("S", 11),
                card("D", 9), card("D", 10), card("D", 11)));
        service.attack(room.id, "u1", "6H");
        service.take(room.id, "u2");

        // Защищающийся забрал карты со стола — у него их больше шести,
        // но из колоды ему ничего не добрали.
        assertThat(room.players.get(1).hand).hasSize(7);
        assertThat(room.players.get(0).hand).hasSize(6);
    }

    @Test
    void playerWithoutCardsIsOutAndLastWithCardsIsDurak() {
        DurakRoom room = room(2);
        prepare(room, "H",
                List.of(card("H", 6), card("C", 9)),
                List.of(card("H", 8)));
        service.attack(room.id, "u1", "6H");
        service.defend(room.id, "u2", 0, "8H");
        service.pass(room.id, "u1");

        assertThat(room.players.get(1).out).isTrue();
        assertThat(room.status).isEqualTo(DurakRoom.Status.FINISHED);
        assertThat(room.loserId).isEqualTo("u1");
    }

    @Test
    void leavingActivePlayerForfeitsGame() {
        DurakRoom room = room(2);
        prepare(room, "H",
                List.of(card("H", 6), card("C", 9)),
                List.of(card("H", 8), card("D", 9)));
        service.attack(room.id, "u1", "6H");

        service.leave(room.id, "u2");

        assertThat(room.players.get(1).out).isTrue();
        assertThat(room.status).isEqualTo(DurakRoom.Status.FINISHED);
        assertThat(room.loserId).isEqualTo("u1");
        assertThat(room.table).isEmpty();
    }

    @Test
    void defenderCannotAttackAndAttackerCannotDefend() {
        DurakRoom room = room(2);
        prepare(room, "H",
                List.of(card("H", 6)),
                List.of(card("H", 8)));

        assertThatThrownBy(() -> service.attack(room.id, "u2", "8H"))
                .isInstanceOf(IllegalArgumentException.class);
        service.attack(room.id, "u1", "6H");

        assertThatThrownBy(() -> service.defend(room.id, "u1", 0, "8H"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void boutEndsOnlyWhenAllAttackersWithCardsSayBito() {
        DurakRoom room = threePlayers();
        prepare(room, "S",
                List.of(card("H", 6)),
                List.of(card("H", 8), card("S", 9)),
                List.of(card("H", 6)));

        service.attack(room.id, "u1", "6H");
        service.defend(room.id, "u2", 0, "8H");
        service.pass(room.id, "u1");

        assertThat(room.table).hasSize(1);
        assertThat(room.passedAttackers).contains("u1");

        service.pass(room.id, "u3");

        assertThat(room.table).isEmpty();
        assertThat(room.passedAttackers).isEmpty();
    }

    private DurakRoom room(int players) {
        DurakRoom room = service.create("u1", "A", "test", players);
        for (int i = 2; i <= players; i++) {
            service.join(room.id, "u" + i, "P" + i);
        }
        service.start(room.id, "u1");
        return room;
    }

    private DurakRoom threePlayers() {
        return room(3);
    }

    private void prepare(DurakRoom room, String trump, List<DurakCard> first, List<DurakCard> second) {
        prepare(room, trump, first, second, List.of());
    }

    private void prepare(
            DurakRoom room,
            String trump,
            List<DurakCard> first,
            List<DurakCard> second,
            List<DurakCard> third
    ) {
        room.deck.clear();
        room.discard.clear();
        room.table.clear();
        room.trumpCard = card(trump, 6);
        room.trumpSuit = trump;
        room.players.forEach(player -> {
            player.hand.clear();
            player.out = false;
            player.connected = true;
        });
        room.players.get(0).hand.addAll(first);
        room.players.get(1).hand.addAll(second);
        if (room.players.size() > 2) {
            room.players.get(2).hand.addAll(third);
        }
        room.attackerIndex = 0;
        room.defenderIndex = 1;
        room.status = DurakRoom.Status.PLAYING;
        room.loserId = null;
    }

    private DurakCard card(String suit, int rank) {
        return new DurakCard(suit, rank);
    }
}
