package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import ru.zhendozzz.tgbot.messageStatBot.config.NotifyProperties;
import ru.zhendozzz.tgbot.messageStatBot.dto.ApiResponse;
import ru.zhendozzz.tgbot.messageStatBot.dto.NotifyRequest;
import ru.zhendozzz.tgbot.messageStatBot.service.SuperAdminNotifyService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SuperAdminNotifyControllerTest {

    private final SuperAdminNotifyService service = mock(SuperAdminNotifyService.class);
    private final NotifyProperties properties = new NotifyProperties();
    private final SuperAdminNotifyController controller = new SuperAdminNotifyController(properties, service);

    @Test
    void sendsNotificationFromAllowedIp() {
        ResponseEntity<ApiResponse> response = controller.notifySuperAdmin(request(), http("176.193.70.219"));

        assertThat(response.getStatusCodeValue()).isEqualTo(200);
        assertThat(response.getBody().getSuccess()).isTrue();
        verify(service).send("Новая заявка", "https://vk.com/manage/requests?gid=1", "Открыть заявки");
    }

    @Test
    void rejectsForeignIp() {
        ResponseEntity<ApiResponse> response = controller.notifySuperAdmin(request(), http("203.0.113.10"));

        assertThat(response.getStatusCodeValue()).isEqualTo(403);
        verifyNoInteractions(service);
    }

    @Test
    void requiresServiceTokenWhenConfigured() {
        properties.setServiceToken("s3cret");

        ResponseEntity<ApiResponse> withoutToken = controller.notifySuperAdmin(request(), http("176.193.70.219"));
        assertThat(withoutToken.getStatusCodeValue()).isEqualTo(403);

        MockHttpServletRequest withToken = http("176.193.70.219");
        withToken.addHeader("X-Notify-Token", "s3cret");
        ResponseEntity<ApiResponse> withCorrectToken = controller.notifySuperAdmin(request(), withToken);
        assertThat(withCorrectToken.getStatusCodeValue()).isEqualTo(200);
    }

    @Test
    void rejectsNonVkUrl() {
        NotifyRequest request = request();
        request.setUrl("https://evil.example/phish");

        ResponseEntity<ApiResponse> response = controller.notifySuperAdmin(request, http("176.193.70.219"));

        assertThat(response.getStatusCodeValue()).isEqualTo(400);
        verifyNoInteractions(service);
    }

    @Test
    void acceptsVkRuUrl() {
        NotifyRequest request = request();
        request.setUrl("https://vk.ru/urmarytrip/settings/requests");

        ResponseEntity<ApiResponse> response = controller.notifySuperAdmin(request, http("176.193.70.219"));

        assertThat(response.getStatusCodeValue()).isEqualTo(200);
        verify(service).send("Новая заявка", "https://vk.ru/urmarytrip/settings/requests", "Открыть заявки");
    }

    @Test
    void openPageTriesVkAppDeepLink() {
        ResponseEntity<String> response = controller.open();

        assertThat(response.getStatusCodeValue()).isEqualTo(200);
        assertThat(response.getBody()).contains("vk://vk.com/urmarytrip/settings/requests");
        assertThat(response.getBody()).contains("https://vk.com/urmarytrip/settings/requests");
    }

    private static NotifyRequest request() {
        NotifyRequest request = new NotifyRequest();
        request.setText("Новая заявка");
        request.setUrl("https://vk.com/manage/requests?gid=1");
        request.setButtonText("Открыть заявки");
        return request;
    }

    private static MockHttpServletRequest http(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Real-IP", ip);
        return request;
    }
}
