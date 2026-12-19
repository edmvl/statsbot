package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import ru.zhendozzz.tgbot.messageStatBot.dto.UserNameDto;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatSettings;
import ru.zhendozzz.tgbot.messageStatBot.entity.Log;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChatSettingsRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SummaryServiceTest {

    private static final String CHAT = "-100500";
    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    private final LogRepo logRepo = mock(LogRepo.class);
    private final SettingsService settingsService = mock(SettingsService.class);
    private final ChatSettingsRepo chatSettingsRepo = mock(ChatSettingsRepo.class);
    private final MessageExecutor messageExecutor = mock(MessageExecutor.class);

    private SummaryService service() {
        SummaryService service = new SummaryService(logRepo, settingsService, chatSettingsRepo, messageExecutor);
        ReflectionTestUtils.setField(service, "apiKey", "test-key");
        ReflectionTestUtils.setField(service, "baseUrl", "https://api.deepseek.com");
        ReflectionTestUtils.setField(service, "model", "deepseek-chat");
        ReflectionTestUtils.setField(service, "maxInputChars", 20_000);
        ReflectionTestUtils.setField(service, "maxMessageChars", 300);
        ReflectionTestUtils.setField(service, "minMessages", 15);
        ReflectionTestUtils.setField(service, "temperature", 0.9);
        return service;
    }

    private MockRestServiceServer server(SummaryService service) {
        RestTemplate restTemplate = (RestTemplate) ReflectionTestUtils.getField(service, "restTemplate");
        return MockRestServiceServer.bindTo(restTemplate).build();
    }

    private List<Log> messages(int count) {
        List<Log> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Log log = new Log();
            log.setChatId(CHAT);
            log.setUserId("42");
            log.setText("сообщение " + i);
            log.setDateTime(DAY.atTime(10, 0).plusMinutes(i));
            result.add(log);
        }
        return result;
    }

    private ChatSettings setting(String name, String value) {
        ChatSettings setting = new ChatSettings();
        setting.setChatId(CHAT);
        setting.setSettingName(name);
        setting.setSettingValue(value);
        return setting;
    }

    private Log message(String userId, String text) {
        Log log = new Log();
        log.setChatId(CHAT);
        log.setUserId(userId);
        log.setText(text);
        log.setDateTime(DAY.atTime(10, 0));
        return log;
    }

    @Test
    void doesNothingWithoutApiKey() {
        SummaryService service = new SummaryService(logRepo, settingsService, chatSettingsRepo, messageExecutor);
        ReflectionTestUtils.setField(service, "apiKey", "");

        assertThat(service.summarizePreviousDay()).isZero();
        assertThat(service.summarizeChat(CHAT, DAY)).isFalse();
        verify(logRepo, never()).findForSummary(anyString(), any(), any());
    }

    @Test
    void skipsDayWithTooFewMessages() {
        SummaryService service = service();
        when(logRepo.findForSummary(eq(CHAT), any(), any())).thenReturn(messages(5));

        assertThat(service.summarizeChat(CHAT, DAY)).isFalse();
        verify(messageExecutor, never()).sendMessage(anyString(), anyString());
    }

    @Test
    void skipsWhenAlreadySummarized() {
        SummaryService service = service();
        ChatSettings done = new ChatSettings();
        done.setChatId(CHAT);
        done.setSettingName(SummaryService.LAST_DATE_SETTING);
        done.setSettingValue(DAY.toString());
        when(chatSettingsRepo.findFirstByChatIdAndSettingName(CHAT, SummaryService.LAST_DATE_SETTING))
                .thenReturn(done);

        assertThat(service.summarizeChat(CHAT, DAY)).isFalse();
        verify(logRepo, never()).findForSummary(anyString(), any(), any());
    }

    @Test
    void sendsSummaryAndRemembersDate() {
        SummaryService service = service();
        MockRestServiceServer server = server(service);
        when(logRepo.findForSummary(eq(CHAT), any(), any())).thenReturn(messages(20));
        when(messageExecutor.sendMessage(eq(CHAT), anyString())).thenReturn(10);
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(content().string(containsString("\"model\":\"deepseek-chat\"")))
                .andExpect(content().string(containsString("ехидный летописец")))
                .andExpect(content().string(containsString("чуваш")))
                .andExpect(content().string(containsString("кличк")))
                .andExpect(content().string(containsString("не пропускай")))
                .andExpect(content().string(containsString("разные люди")))
                .andExpect(content().string(not(containsString("\"max_tokens\""))))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"• Обсудили поездку\"}}],"
                        + "\"usage\":{\"prompt_tokens\":1200,\"completion_tokens\":80}}", MediaType.APPLICATION_JSON));

        assertThat(service.summarizeChat(CHAT, DAY)).isTrue();
        server.verify();

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(messageExecutor).sendMessage(eq(CHAT), text.capture());
        assertThat(text.getValue())
                .contains("Дневник чата за 25.11.2026")
                .contains("Обсудили поездку")
                .doesNotContain("Больше всех строчили")
                .doesNotContain("Активнее всех");

        verify(chatSettingsRepo, atLeastOnce()).save(argThat(setting ->
                SummaryService.LAST_DATE_SETTING.equals(setting.getSettingName())
                        && DAY.toString().equals(setting.getSettingValue())));
        verify(chatSettingsRepo, atLeastOnce()).save(argThat(setting ->
                SummaryService.LAST_MESSAGE_SETTING.equals(setting.getSettingName())
                        && "10".equals(setting.getSettingValue())));
    }

    @Test
    void dropsBrokenTailWhenModelStopsAtItsOwnLimit() {
        SummaryService service = service();
        MockRestServiceServer server = server(service);
        when(logRepo.findForSummary(eq(CHAT), any(), any())).thenReturn(messages(20));
        when(messageExecutor.sendMessage(eq(CHAT), anyString())).thenReturn(10);
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":"
                        + "\"• Первая строка.\\n• Обрыв на полусло\"},\"finish_reason\":\"length\"}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(service.summarizeChat(CHAT, DAY)).isTrue();
        server.verify();

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(messageExecutor).sendMessage(eq(CHAT), text.capture());
        assertThat(text.getValue()).contains("Первая строка").doesNotContain("Обрыв");
    }

    @Test
    void forceResendDeletesPreviousSummary() {
        SummaryService service = service();
        MockRestServiceServer server = server(service);
        when(logRepo.findForSummary(eq(CHAT), any(), any())).thenReturn(messages(20));
        when(messageExecutor.sendMessage(eq(CHAT), anyString())).thenReturn(99);
        when(chatSettingsRepo.findFirstByChatIdAndSettingName(CHAT, SummaryService.LAST_DATE_SETTING))
                .thenReturn(setting(SummaryService.LAST_DATE_SETTING, DAY.toString()));
        when(chatSettingsRepo.findFirstByChatIdAndSettingName(CHAT, SummaryService.LAST_MESSAGE_SETTING))
                .thenReturn(setting(SummaryService.LAST_MESSAGE_SETTING, "77,78"));
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"• Новое саммари\"}}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(service.summarizeChat(CHAT, DAY, true)).isTrue();

        verify(messageExecutor).deleteMessage(Long.valueOf(CHAT), 77);
        verify(messageExecutor).deleteMessage(Long.valueOf(CHAT), 78);
    }

    @Test
    void forceResendFindsLegacySummaryInBotHistory() {
        SummaryService service = service();
        MockRestServiceServer server = server(service);
        when(logRepo.findForSummary(eq(CHAT), any(), any())).thenReturn(messages(20));
        when(messageExecutor.sendMessage(eq(CHAT), anyString())).thenReturn(99);
        when(chatSettingsRepo.findFirstByChatIdAndSettingName(CHAT, SummaryService.LAST_DATE_SETTING))
                .thenReturn(setting(SummaryService.LAST_DATE_SETTING, DAY.toString()));
        when(chatSettingsRepo.findFirstByChatIdAndSettingName(CHAT, SummaryService.LAST_MESSAGE_SETTING))
                .thenReturn(null);
        Log legacy = new Log();
        legacy.setMessageId(55);
        when(logRepo.findSummaryMessages(eq(CHAT), anyString(), anyString())).thenReturn(List.of(legacy));
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"• Новое саммари\"}}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(service.summarizeChat(CHAT, DAY, true)).isTrue();

        verify(messageExecutor).deleteMessage(Long.valueOf(CHAT), 55);
        // Новое сообщение не должно попасть под удаление: иначе оно исчезнет сразу после отправки.
        verify(messageExecutor, never()).deleteMessage(anyLong(), eq(99));
    }

    @Test
    void doesNotMarkDateWhenApiFails() {
        SummaryService service = service();
        MockRestServiceServer server = server(service);
        when(logRepo.findForSummary(eq(CHAT), any(), any())).thenReturn(messages(20));
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).body("{\"error\":\"rate limit\"}"));

        assertThat(service.summarizeChat(CHAT, DAY)).isFalse();
        verify(messageExecutor, never()).sendMessage(anyString(), anyString());
        verify(chatSettingsRepo, never()).save(any(ChatSettings.class));
    }

    @Test
    void doesNotMarkDateWhenDeliveryFails() {
        SummaryService service = service();
        MockRestServiceServer server = server(service);
        when(logRepo.findForSummary(eq(CHAT), any(), any())).thenReturn(messages(20));
        when(messageExecutor.sendMessage(eq(CHAT), anyString())).thenReturn(null);
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"• Итог\"}}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(service.summarizeChat(CHAT, DAY)).isFalse();
        verify(chatSettingsRepo, never()).save(any(ChatSettings.class));
    }

    @Test
    void alwaysUsesSarcasticPrompt() {
        SummaryService service = service();

        assertThat(service.systemPrompt())
                .contains("ехидный летописец")
                .contains("Кличка — дополнение к имени")
                .contains("Пункт без имени — брак");
    }

    @Test
    void doesNotSendWhenModelReturnsEmptyContent() {
        SummaryService service = service();
        MockRestServiceServer server = server(service);
        when(logRepo.findForSummary(eq(CHAT), any(), any())).thenReturn(messages(20));
        // Так отвечает reasoning-модель, когда max_tokens ушёл на размышления.
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"\"},"
                        + "\"finish_reason\":\"length\"}],\"usage\":{\"prompt_tokens\":100,\"completion_tokens\":500,"
                        + "\"completion_tokens_details\":{\"reasoning_tokens\":500}}}", MediaType.APPLICATION_JSON));

        assertThat(service.summarizeChat(CHAT, DAY)).isFalse();
        verify(messageExecutor, never()).sendMessage(anyString(), anyString());
        verify(chatSettingsRepo, never()).save(any(ChatSettings.class));
    }

    @Test
    void dialogKeepsAuthorAndTruncatesLongMessages() {
        SummaryService service = service();
        when(logRepo.findNamesByIds(any())).thenReturn(List.of());
        Log longMessage = new Log();
        longMessage.setChatId(CHAT);
        longMessage.setUserId("42");
        longMessage.setText("я".repeat(500));
        longMessage.setDateTime(DAY.atTime(9, 0));
        Log shortMessage = new Log();
        shortMessage.setChatId(CHAT);
        shortMessage.setUserId("42");
        shortMessage.setText("короткое");
        shortMessage.setDateTime(DAY.atTime(9, 1));

        String dialog = service.buildDialog(List.of(longMessage, shortMessage));

        assertThat(dialog).contains("42 [1]: ").contains("короткое");
        assertThat(dialog.lines().findFirst().orElse(""))
                .startsWith("42 [1]: ")
                .hasSizeLessThanOrEqualTo(310);
    }

    @Test
    void dialogNumbersAuthorsSoNamesakesAreNotMerged() {
        SummaryService service = service();
        UserNameDto first = mock(UserNameDto.class);
        when(first.getId()).thenReturn("1");
        when(first.getName()).thenReturn("Evgeniy Dmitriev");
        UserNameDto second = mock(UserNameDto.class);
        when(second.getId()).thenReturn("2");
        when(second.getName()).thenReturn("Evgenii");
        when(logRepo.findNamesByIds(any())).thenReturn(List.of(first, second));

        String dialog = service.buildDialog(List.of(
                message("1", "я в Чебоксарах"),
                message("2", "а я в Урмарах")));

        assertThat(dialog)
                .contains("Evgeniy Dmitriev [1]: я в Чебоксарах")
                .contains("Evgenii [2]: а я в Урмарах");
    }

    @Test
    void dialogIncludesReplyContext() {
        SummaryService service = service();
        UserNameDto first = mock(UserNameDto.class);
        when(first.getId()).thenReturn("1");
        when(first.getName()).thenReturn("Иван");
        UserNameDto second = mock(UserNameDto.class);
        when(second.getId()).thenReturn("2");
        when(second.getName()).thenReturn("Пётр");
        when(logRepo.findNamesByIds(any())).thenReturn(List.of(first, second));

        Log original = message("1", "привет");
        original.setMessageId(10);
        Log reply = message("2", "ответ");
        reply.setMessageId(11);
        reply.setReplyToMessageId(10);

        String dialog = service.buildDialog(List.of(original, reply));

        assertThat(dialog).contains("[в ответ на Иван: привет] ответ");
    }

    @Test
    void splitsLongSummaryIntoTelegramParts() {
        SummaryService service = service();

        List<String> parts = service.compose(DAY, "я".repeat(5000));

        assertThat(parts).hasSize(2);
        assertThat(parts).allMatch(part -> part.length() <= 4000);
    }

    @Test
    void trimsBrokenTailAndServiceTags() {
        SummaryService service = service();

        assertThat(service.trimIncomplete("• Первая строка.\n• Вторая оборва"))
                .isEqualTo("• Первая строка.");
        assertThat(service.trimIncomplete("• Готово!")).isEqualTo("• Готово!");
        assertThat(service.stripAuthorTags("Иванов [2] опять [3]")).isEqualTo("Иванов опять");
    }

    @Test
    void capLimitsDialogAndKeepsOrder() {
        SummaryService service = service();
        ReflectionTestUtils.setField(service, "maxInputChars", 100);
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            lines.add("строка " + i + " " + "x".repeat(20));
        }

        String capped = service.capLines(lines);

        assertThat(capped.length()).isLessThanOrEqualTo(100);
    }
}
