package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import ru.zhendozzz.tgbot.messageStatBot.config.AdminAuthGuard;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.GraffitiService;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GraffitiControllerTest {

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final GraffitiService graffitiService = mock(GraffitiService.class);
    private final AdminAuthGuard adminAuthGuard = mock(AdminAuthGuard.class);
    private final GraffitiController controller =
            new GraffitiController(currentUserService, graffitiService, adminAuthGuard);

    @Test
    void pagePutsLaunchTargetIntoModel() throws Exception {
        when(currentUserService.idAsString(any())).thenReturn("1");
        when(currentUserService.startParam(any())).thenReturn("graffiti_-100");
        when(graffitiService.chatName("-100")).thenReturn("Чат");
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.page(new MockHttpServletRequest(), new MockHttpServletResponse(), model);

        assertThat(view).isEqualTo("graffiti");
        assertThat(model.get("launchChatId")).isEqualTo("-100");
        assertThat(model.get("launchLabel")).isEqualTo("Чат");
    }

    @Test
    void sendRejectsAnonymousRequest() {
        when(currentUserService.id(any())).thenReturn(null);

        ResponseEntity<Map<String, Object>> response = controller.send(request(), new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void sendCallsServiceForAuthorizedUser() {
        when(currentUserService.id(any())).thenReturn(1L);

        ResponseEntity<Map<String, Object>> response = controller.send(request(), new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(graffitiService).send("data:image/png;base64,abc", "dm", 1L, null);
    }

    @Test
    void sendUsesChatFromSignedStartParam() {
        when(currentUserService.id(any())).thenReturn(1L);
        when(currentUserService.startParam(any())).thenReturn("graffiti_-100");

        ResponseEntity<Map<String, Object>> response = controller.send(request(), new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(graffitiService).send("data:image/png;base64,abc", "-100", 1L, null);
    }

    @Test
    void sendMapsGraffitiExceptionStatus() {
        when(currentUserService.id(any())).thenReturn(1L);
        org.mockito.Mockito.doThrow(new GraffitiService.GraffitiException(403, "Нет доступа"))
                .when(graffitiService).send(anyString(), anyString(), any(), any());

        ResponseEntity<Map<String, Object>> response = controller.send(request(), new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).containsEntry("error", "Нет доступа");
    }

    private GraffitiController.GraffitiSendRequest request() {
        GraffitiController.GraffitiSendRequest request = new GraffitiController.GraffitiSendRequest();
        request.image = "data:image/png;base64,abc";
        return request;
    }
}

