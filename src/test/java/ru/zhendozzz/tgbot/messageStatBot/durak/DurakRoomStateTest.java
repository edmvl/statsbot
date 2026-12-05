package ru.zhendozzz.tgbot.messageStatBot.durak;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DurakRoomStateTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void playingRoomSurvivesJsonRoundTrip() throws Exception {
        DurakService service = new DurakService();
        DurakRoom room = service.create("u1", "A", "test", 3);
        service.join(room.id, "u2", "B");
        service.join(room.id, "u3", "C");
        service.start(room.id, "u1");

        room.table.add(new DurakRoom.TablePair(new DurakCard("H", 6)));
        room.table.get(0).defense = new DurakCard("H", 8);
        room.passedAttackers.add("u2");
        room.othersMayAttack = true;
        room.invitedChats.add("-100");
        room.invites.add(new DurakRoom.Invite("-100", 42));
        room.invitesDeleted = true;
        room.resultChatId = "-100";
        room.resultNotified = true;
        room.scored = true;
        room.log.add("проверка");
        long createdAt = room.createdAt;

        String json = mapper.writeValueAsString(DurakRoomState.from(room));
        DurakRoom restored = mapper.readValue(json, DurakRoomState.class).toRoom();

        assertThat(restored.id).isEqualTo(room.id);
        assertThat(restored.name).isEqualTo("test");
        assertThat(restored.creatorId).isEqualTo("u1");
        assertThat(restored.maxPlayers).isEqualTo(3);
        assertThat(restored.status).isEqualTo(DurakRoom.Status.PLAYING);
        assertThat(restored.players).hasSize(3);
        assertThat(restored.players).allSatisfy(player -> assertThat(player.hand).hasSize(6));
        assertThat(restored.deck).hasSize(room.deck.size());
        assertThat(restored.trumpCard).isEqualTo(room.trumpCard);
        assertThat(restored.trumpSuit).isEqualTo(room.trumpSuit);
        assertThat(restored.attackerIndex).isEqualTo(room.attackerIndex);
        assertThat(restored.defenderIndex).isEqualTo(room.defenderIndex);
        assertThat(restored.table).hasSize(1);
        assertThat(restored.table.get(0).attack).isEqualTo(new DurakCard("H", 6));
        assertThat(restored.table.get(0).defense).isEqualTo(new DurakCard("H", 8));
        assertThat(restored.passedAttackers).containsExactly("u2");
        assertThat(restored.othersMayAttack).isTrue();
        assertThat(restored.invitedChats).containsExactly("-100");
        assertThat(restored.invites).hasSize(1);
        assertThat(restored.invites.get(0).chatId).isEqualTo("-100");
        assertThat(restored.invites.get(0).messageId).isEqualTo(42);
        assertThat(restored.invitesDeleted).isTrue();
        assertThat(restored.resultChatId).isEqualTo("-100");
        assertThat(restored.resultNotified).isTrue();
        assertThat(restored.scored).isTrue();
        assertThat(restored.log).contains("проверка");
        assertThat(restored.createdAt).isEqualTo(createdAt);
    }

    @Test
    void waitingRoomSurvivesJsonRoundTrip() throws Exception {
        DurakService service = new DurakService();
        DurakRoom room = service.create("u1", "A", "wait", 2);
        service.join(room.id, "u2", "B");

        String json = mapper.writeValueAsString(DurakRoomState.from(room));
        DurakRoom restored = mapper.readValue(json, DurakRoomState.class).toRoom();

        assertThat(restored.status).isEqualTo(DurakRoom.Status.WAITING);
        assertThat(restored.players).hasSize(2);
        assertThat(restored.deck).isEmpty();
        assertThat(restored.trumpCard).isNull();
        assertThat(restored.trumpSuit).isNull();
        assertThat(restored.attackerIndex).isEqualTo(-1);
        assertThat(restored.defenderIndex).isEqualTo(-1);
    }

    @Test
    void cardIdsParseBothWays() {
        for (DurakCard card : new DurakCard[]{
                new DurakCard("S", 6), new DurakCard("H", 10),
                new DurakCard("D", 11), new DurakCard("C", 14)}) {
            assertThat(DurakCard.parse(card.id())).isEqualTo(card);
        }
    }
}
