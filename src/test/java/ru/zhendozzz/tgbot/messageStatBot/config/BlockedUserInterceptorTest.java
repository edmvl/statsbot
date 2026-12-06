package ru.zhendozzz.tgbot.messageStatBot.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import ru.zhendozzz.tgbot.messageStatBot.entity.BlockedUser;
import ru.zhendozzz.tgbot.messageStatBot.service.BlockedUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BlockedUserInterceptorTest {

    private final BlockedUserService blockedUserService = mock(BlockedUserService.class);
    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final BlockedUserInterceptor interceptor =
            new BlockedUserInterceptor(blockedUserService, currentUserService);

    @Test
    void blocksUserInMiniApp() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(currentUserService.idAsString(any())).thenReturn("42");
        BlockedUser blocked = new BlockedUser();
        blocked.setReason("спам");
        when(blockedUserService.find("42")).thenReturn(blocked);

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("спам");
    }

    @Test
    void allowsUnblockedUser() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(currentUserService.idAsString(any())).thenReturn("42");
        when(blockedUserService.find("42")).thenReturn(null);

        boolean allowed = interceptor.preHandle(request, response, new Object());

        assertThat(allowed).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
