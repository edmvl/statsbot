package ru.zhendozzz.tgbot.messageStatBot.durak;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DurakServicePersistenceTest {

    @Test
    void savesRoomAfterCreateAndRestoresItOnStartup() {
        DurakRoomStore store = mock(DurakRoomStore.class);
        DurakService service = new DurakService();
        ReflectionTestUtils.setField(service, "store", store);

        DurakRoom room = service.create("u1", "A", "test", 2);

        verify(store).save(room);
        assertThat(room.players.get(0).connected).isTrue();

        when(store.loadAll()).thenReturn(List.of(room));
        DurakService restored = new DurakService();
        ReflectionTestUtils.setField(restored, "store", store);
        restored.afterPropertiesSet();

        assertThat(restored.find(room.id)).isSameAs(room);
        assertThat(room.players.get(0).connected).isFalse();
    }

    @Test
    void finishedRoomIsDeletedInsteadOfSaved() {
        DurakRoomStore store = mock(DurakRoomStore.class);
        DurakService service = new DurakService();
        ReflectionTestUtils.setField(service, "store", store);

        DurakRoom room = service.create("u1", "A", "test", 2);
        room.status = DurakRoom.Status.FINISHED;
        room.finishedAt = System.currentTimeMillis();

        when(store.loadAll()).thenReturn(List.of(room));
        DurakService restored = new DurakService();
        ReflectionTestUtils.setField(restored, "store", store);
        restored.afterPropertiesSet();

        verify(store).delete(room.id);
        assertThat(restored.find(room.id)).isNull();
    }
}
