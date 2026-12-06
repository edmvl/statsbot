package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlockedUser;
import ru.zhendozzz.tgbot.messageStatBot.repo.BlockedUserRepo;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BlockedUserServiceTest {

    private final BlockedUserRepo repo = mock(BlockedUserRepo.class);
    private final BlockedUserService service = new BlockedUserService(repo);

    @Test
    void blocksAndUpdatesExistingUser() {
        when(repo.findById("42")).thenReturn(Optional.empty());

        service.block("42", "Иван", "спам жалобами", "1");

        ArgumentCaptor<BlockedUser> captor = ArgumentCaptor.forClass(BlockedUser.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo("42");
        assertThat(captor.getValue().getReason()).isEqualTo("спам жалобами");
        assertThat(captor.getValue().getBlockedBy()).isEqualTo("1");
    }

    @Test
    void checksAndRemovesBlock() {
        when(repo.existsByUserId("42")).thenReturn(true);
        when(repo.existsById("42")).thenReturn(true);

        assertThat(service.isBlocked("42")).isTrue();
        service.unblock("42");

        verify(repo).deleteById("42");
    }
}
