package ru.zhendozzz.tgbot.messageStatBot.durak;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ru.zhendozzz.tgbot.messageStatBot.entity.DurakScore;
import ru.zhendozzz.tgbot.messageStatBot.repo.DurakScoreRepo;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DurakScoreServiceTest {

    private final DurakScoreRepo repo = mock(DurakScoreRepo.class);
    private final DurakScoreService service = new DurakScoreService(repo);

    @Test
    void winnersGetPointsAndLoserOnlyGames() {
        DurakRoom room = room();
        when(repo.findById("u1")).thenReturn(Optional.empty());
        when(repo.findById("u2")).thenReturn(Optional.empty());
        when(repo.findById("u3")).thenReturn(Optional.empty());

        service.awardIfFinished(room);

        ArgumentCaptor<List<DurakScore>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(3);
        assertThat(captor.getValue())
                .filteredOn(score -> "u1".equals(score.getUserId()))
                .singleElement()
                .satisfies(score -> {
                    assertThat(score.getPoints()).isEqualTo(3);
                    assertThat(score.getWins()).isEqualTo(1);
                    assertThat(score.getGames()).isEqualTo(1);
                });
        assertThat(captor.getValue())
                .filteredOn(score -> "u2".equals(score.getUserId()))
                .singleElement()
                .satisfies(score -> {
                    assertThat(score.getPoints()).isEqualTo(3);
                    assertThat(score.getWins()).isEqualTo(1);
                    assertThat(score.getGames()).isEqualTo(1);
                });
        assertThat(captor.getValue())
                .filteredOn(score -> "u3".equals(score.getUserId()))
                .singleElement()
                .satisfies(score -> {
                    assertThat(score.getPoints()).isZero();
                    assertThat(score.getWins()).isZero();
                    assertThat(score.getGames()).isEqualTo(1);
                });
    }

    @Test
    void forfeitedPlayerDoesNotGetPoints() {
        DurakRoom room = room();
        room.player("u1").forfeited = true;
        when(repo.findById(any())).thenReturn(Optional.empty());

        service.awardIfFinished(room);

        ArgumentCaptor<List<DurakScore>> captor = ArgumentCaptor.forClass(List.class);
        verify(repo).saveAll(captor.capture());
        assertThat(captor.getValue())
                .filteredOn(score -> "u1".equals(score.getUserId()))
                .singleElement()
                .satisfies(score -> assertThat(score.getPoints()).isZero());
    }

    @Test
    void awardsOnlyOncePerRoom() {
        DurakRoom room = room();
        when(repo.findById(any())).thenReturn(Optional.empty());

        service.awardIfFinished(room);
        service.awardIfFinished(room);

        verify(repo, times(1)).saveAll(any());
    }

    @Test
    void topMapsPlaces() {
        DurakScore first = score("u1", "Иван", 12, 4, 5);
        DurakScore second = score("u2", "Пётр", 6, 2, 4);
        when(repo.findTop()).thenReturn(List.of(first, second));

        List<java.util.Map<String, Object>> top = service.top();

        assertThat(top).hasSize(2);
        assertThat(top.get(0)).containsEntry("place", 1)
                .containsEntry("name", "Иван")
                .containsEntry("points", 12)
                .containsEntry("wins", 4);
        assertThat(top.get(1)).containsEntry("place", 2)
                .containsEntry("name", "Пётр");
    }

    private DurakRoom room() {
        DurakRoom room = new DurakRoom("R1", "Стол", "u1", 3);
        room.players.add(new DurakPlayer("u1", "Иван"));
        room.players.add(new DurakPlayer("u2", "Пётр"));
        room.players.add(new DurakPlayer("u3", "Сидор"));
        room.status = DurakRoom.Status.FINISHED;
        room.loserId = "u3";
        return room;
    }

    private DurakScore score(String id, String name, int points, int wins, int games) {
        DurakScore score = new DurakScore();
        score.setUserId(id);
        score.setUserName(name);
        score.setPoints(points);
        score.setWins(wins);
        score.setGames(games);
        return score;
    }
}
