package ru.zhendozzz.tgbot.messageStatBot.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import ru.zhendozzz.tgbot.messageStatBot.service.SettingsService;
import ru.zhendozzz.tgbot.messageStatBot.service.TelegramWebAppAuthService;
import ru.zhendozzz.tgbot.messageStatBot.util.TelegramRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminAuthGuardTest {

    private final TelegramWebAppAuthService authService = mock(TelegramWebAppAuthService.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final AdminAuthGuard guard = new AdminAuthGuard(authService, settingsService);

    @Test
    void anyTelegramUserCanOpenBoard() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TelegramRequest.AUTH_HEADER, "valid-data");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(authService.getVerifiedUserId("valid-data")).thenReturn(42L);

        assertThat(guard.allowAnyTelegram(request, response)).isTrue();
    }

    @Test
    void boardWithoutTelegramAuthIsNotOpened() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(guard.allowAnyTelegram(request, response)).isFalse();
        assertThat(response.getContentAsString()).isNotEmpty();
    }
}
