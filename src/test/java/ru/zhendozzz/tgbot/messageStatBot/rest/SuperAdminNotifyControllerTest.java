package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import ru.zhendozzz.tgbot.messageStatBot.config.NotifyProperties;
import ru.zhendozzz.tgbot.messageStatBot.dto.ApiResponse;
import ru.zhendozzz.tgbot.messageStatBot.dto.NotifyRequest;
import ru.zhendozzz.tgbot.messageStatBot.dto.TgDeleteRequest;
import ru.zhendozzz.tgbot.messageStatBot.dto.TgMessage;
import ru.zhendozzz.tgbot.messageStatBot.dto.TripEditRequest;
import ru.zhendozzz.tgbot.messageStatBot.dto.TripPostRequest;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.EditMessageResult;
import ru.zhendozzz.tgbot.messageStatBot.service.SuperAdminNotifyService;
import ru.zhendozzz.tgbot.messageStatBot.service.TripChannelNotifyService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SuperAdminNotifyControllerTest {

    private final SuperAdminNotifyService service = mock(SuperAdminNotifyService.class);
    private final TripChannelNotifyService tripService = mock(TripChannelNotifyService.class);
    private final NotifyProperties properties = new NotifyProperties();
    private final SuperAdminNotifyController controller = new SuperAdminNotifyController(properties, service, tripService);

    @Test
    void sendsNotificationFromAllowedIp() {
        ResponseEntity<ApiResponse> response = controller.notifySuperAdmin(request(), http("176.193.70.219"));

        assertThat(response.getStatusCodeValue()).isEqualTo(200);
        assertThat(response.getBody().getSuccess()).isTrue();
        verify(service).send("Новая заявка", "https://vk.com/manage/requests?gid=1", "Открыть заявки");
    }

    @Test
    void forwardsPostToTripChannel() {
        when(tripService.send("Текст")).thenReturn(new TgMessage(-100123L, 42));
        TripPostRequest request = new TripPostRequest();
        request.setText("Текст");

        ResponseEntity<java.util.Map<String, Object>> response =
                controller.tripPost(request, http("176.193.70.219"));

        assertThat(response.getStatusCodeValue()).isEqualTo(200);
        assertThat(response.getBody())
                .containsEntry("chatId", -100123L)
                .containsEntry("messageId", 42);
        verify(tripService).send("Текст");
    }

    @Test
    void editsTripChannelPost() {
        when(tripService.edit(-100123L, 42, "Новый текст")).thenReturn(EditMessageResult.EDITED);
        TripEditRequest request = new TripEditRequest();
        request.setChatId(-100123L);
        request.setMessageId(42);
        request.setText("Новый текст");

        ResponseEntity<java.util.Map<String, Object>> response =
                controller.tripEdit(request, http("176.193.70.219"));

        assertThat(response.getStatusCodeValue()).isEqualTo(200);
        assertThat(response.getBody())
                .containsEntry("chatId", -100123L)
                .containsEntry("messageId", 42);
        verify(tripService).edit(-100123L, 42, "Новый текст");
    }

    @Test
    void reportsMissingTripChannelPost() {
        when(tripService.edit(-100123L, 42, "Новый текст")).thenReturn(EditMessageResult.NOT_FOUND);
        TripEditRequest request = new TripEditRequest();
        request.setChatId(-100123L);
        request.setMessageId(42);
        request.setText("Новый текст");

        ResponseEntity<java.util.Map<String, Object>> response =
                controller.tripEdit(request, http("176.193.70.219"));

        assertThat(response.getStatusCodeValue()).isEqualTo(404);
    }

    @Test
    void deletesTgMessage() {
        TgDeleteRequest request = new TgDeleteRequest();
        request.setChatId(-100123L);
        request.setMessageId(42);

        ResponseEntity<java.util.Map<String, Object>> response =
                controller.tgDelete(request, http("176.193.70.219"));

        assertThat(response.getStatusCodeValue()).isEqualTo(200);
        verify(tripService).delete(-100123L, 42);
    }

    @Test
    void rejectsTripPostFromForeignIp() {
        TripPostRequest request = new TripPostRequest();
        request.setText("Текст");

        ResponseEntity<java.util.Map<String, Object>> response =
                controller.tripPost(request, http("203.0.113.10"));

        assertThat(response.getStatusCodeValue()).isEqualTo(403);
        verifyNoInteractions(tripService);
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
