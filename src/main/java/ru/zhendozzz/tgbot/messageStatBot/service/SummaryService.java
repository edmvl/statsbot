package ru.zhendozzz.tgbot.messageStatBot.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import ru.zhendozzz.tgbot.messageStatBot.dto.UserNameDto;
import ru.zhendozzz.tgbot.messageStatBot.entity.ChatSettings;
import ru.zhendozzz.tgbot.messageStatBot.entity.Log;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.ChatSettingsRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * Ежедневное саммари переписки: собирает сообщения чата за прошедшие сутки,
 * просит DeepSeek сделать краткий пересказ и публикует его в чат.
 *
 * <p>Работает по настройке {@code enable_summary} конкретного чата. Ключ API —
 * отдельный ({@code summary.api-key}), чтобы расходы и отзыв доступа не задевали
 * остальные интеграции. Без ключа сервис молча выключен.</p>
 */
@Service
@Slf4j
public class SummaryService {

    /** Дата последнего отправленного саммари — защита от повторной отправки. */
    static final String LAST_DATE_SETTING = "summary_last_date";

    /** id сообщений последнего саммари — чтобы при пересланном заново убрать старое. */
    static final String LAST_MESSAGE_SETTING = "summary_last_message_id";

    private static final int TELEGRAM_MESSAGE_LIMIT = 4000;

    /** Цены DeepSeek Flash, $ за 1M токенов — только для оценки расхода в логе. */
    private static final double PRICE_INPUT = 0.30;
    private static final double PRICE_OUTPUT = 1.20;

    /** Системный промпт одним текстом; %s — необязательная форма подачи на сегодня. */
    private static final String SYSTEM_PROMPT_SARCASTIC = """
            Ты — ехидный летописец Telegram-чата и его главный тролль. Твоя задача — не пересказать
            день, а высмеять каждого, кто в нём отметился. Подкалывай конкретные действия,
            а не поведение «в целом»: за что человек взялся, какую чушь утверждал, какие
            советы раздавал, о чём спрашивал в десятый раз, как переобувался, какие простыни
            настрочил, что анонсировал и не сделал. Цепляйся к его собственным словам —
            цитата или узнаваемый пересказ фразы смешнее любого ярлыка.
            6–8 пунктов, каждый — одна короткая строка. В каждом пункте — конкретный человек
            и его конкретный залёт; если активных больше восьми — по двое в пункте, но никого,
            кто написал больше пары сообщений, не пропускай. Всем сестрам по серьгам,
            а самым активным — по две, но без цифр и рейтингов.
            Каждому придумай новую обидную кличку из его поведения за день: из его темы,
            слов, привычки, обещаний. Кличка — дополнение к имени, а не замена: в каждом пункте
            сначала назови человека так, как он подписан в переписке, и только потом кличку
            в скобках. Пункт без имени — брак. Внутри саммари клички не повторяются, одна и та же
            кличка не достаётся двум людям.
            Не сообщай, кто сколько написал, не ранжируй по активности и не называй самых
            активных: статистика приходит отдельно.
            Чат чувашскоязычный: часть сообщений — чувашский, записанный русскими буквами
            (например, «ыра кун», «мӗнле», «тавтапуҫ», «лайӑх», «ҫапла», «сук», «мӗн»).
            Понимай смысл по контексту и пересказывай по-русски; если фраза непонятна —
            перескажи, о чём шла речь, и пометь её как «(чувашская фраза)».
            У каждого автора в переписке есть номер в квадратных скобках: [1] и [2] — разные люди,
            даже если имена одинаковые или похожие. Не склеивай их, не приписывай реплики
            одного другому; при похожих именах добавь к имени узнаваемую деталь, чтобы было
            понятно, кто это. Номера в саммари не выводи.
            Часть сообщений — ответы на другие сообщения. Фрагмент «[в ответ на автор: …]»
            перед текстом — это контекст реплики, а не отдельное сообщение. Воспринимай такие
            реплики как диалог: кто кому отвечает, кого цитирует и на что реагирует.
            Факты, договорённости и итоги пересказывай точно — ехидной должна быть подача,
            а не правда. Перед отправкой проверь: клички разные и не банальные, в каждом пункте
            есть имя из переписки, кличка и конкретное действие. Без вступлений и без упоминания,
            что это пересказ.
            %s
            """;

    /** Формы подачи ехидного саммари: каждый день новая, чтобы шутки не приедались. */
    private static final String[] SARCASTIC_FORMATS = {
            "",
            "сводка происшествий за сутки",
            "репортаж с места событий",
            "херле ялав сообщает"
    };

    private final LogRepo logRepo;
    private final SettingsService settingsService;
    private final ChatSettingsRepo chatSettingsRepo;
    private final MessageExecutor messageExecutor;

    @Value("${summary.api-key:}")
    private String apiKey;

    @Value("${summary.base-url:https://api.deepseek.com}")
    private String baseUrl;

    @Value("${summary.model:deepseek-flash}")
    private String model;

    @Value("${summary.max-input-chars:20000}")
    private int maxInputChars;

    @Value("${summary.max-message-chars:300}")
    private int maxMessageChars;

    @Value("${summary.min-messages:15}")
    private int minMessages;

    /** Температура генерации: выше — злее и разнообразнее шутки. */
    @Value("${summary.temperature:1}")
    private double temperature;

    private RestTemplate restTemplate;

    public SummaryService(LogRepo logRepo,
                          SettingsService settingsService,
                          ChatSettingsRepo chatSettingsRepo,
                          MessageExecutor messageExecutor) {
        this.logRepo = logRepo;
        this.settingsService = settingsService;
        this.chatSettingsRepo = chatSettingsRepo;
        this.messageExecutor = messageExecutor;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(60_000);
        this.restTemplate = new RestTemplate(factory);
    }

    /**
     * Саммари за прошедший календарный день по всем чатам с включённой настройкой.
     * Запускается в 00:30, когда у DeepSeek действует ночная скидка.
     *
     * @return сколько саммари реально отправлено
     */
    public int summarizePreviousDay() {
        if (isDisabled()) {
            log.info("summary: ключ API не настроен — саммари не делаем");
            return 0;
        }
        LocalDate day = LocalDate.now().minusDays(1);
        int sent = 0;
        for (String chatId : settingsService.findEnabledBySettingName(ChatSettingConstants.ENABLE_SUMMARY)) {
            try {
                if (summarizeChat(chatId, day)) {
                    sent++;
                }
            } catch (Exception e) {
                // Один сломанный чат не должен ронять остальные и повторяться штормом.
                log.error("summary: чат {} за {} не обработан: {}", chatId, day, e.getMessage());
            }
        }
        log.info("summary: за {} отправлено {} саммари", day, sent);
        return sent;
    }

    /** Саммари одного чата за день. {@code true} — отправлено. */
    public boolean summarizeChat(String chatId, LocalDate day) {
        return summarizeChat(chatId, day, false);
    }

    /**
     * Саммари одного чата за день. {@code force=true} — переслать заново, даже если
     * за этот день уже отправляли: старое сообщение удаляется, новое остаётся в чате.
     */
    public boolean summarizeChat(String chatId, LocalDate day, boolean force) {
        if (isDisabled() || (!force && alreadySummarized(chatId, day))) {
            return false;
        }
        LocalDateTime from = day.atStartOfDay();
        List<Log> messages = logRepo.findForSummary(chatId, from, from.plusDays(1));
        if (messages.size() < minMessages) {
            log.info("summary: чат {} за {} — {} сообщений, меньше минимума {}",
                    chatId, day, messages.size(), minMessages);
            return false;
        }
        String dialog = buildDialog(messages);
        String summary = askModel(chatId, day, dialog, messages.size());
        if (summary == null || summary.isBlank()) {
            return false;
        }
        // Сначала запоминаем, что удалять, и только потом отправляем новое: иначе поиск
        // по истории бота найдёт уже отправленные новые сообщения и удалит их же.
        List<Integer> previousIds = force ? previousSummaryIds(chatId, day) : List.of();
        List<Integer> sentIds = new ArrayList<>();
        for (String text : compose(day, summary)) {
            Integer messageId = messageExecutor.sendMessage(chatId, text);
            if (Objects.isNull(messageId)) {
                log.warn("summary: чат {} — саммари не доставлено (часть {})", chatId, sentIds.size() + 1);
                return false;
            }
            sentIds.add(messageId);
        }
        if (force) {
            List<Integer> toDelete = new ArrayList<>(previousIds);
            toDelete.removeAll(sentIds);
            deleteMessages(chatId, toDelete);
        }
        markSummarized(chatId, day, sentIds);
        return true;
    }

    /**
     * Переписка в виде «автор [номер]: текст». Номер — порядковый в этом дне: он нужен,
     * чтобы модель не склеивала разных людей с одинаковыми или похожими именами.
     * Длинные сообщения обрезаются, общий объём ограничивается.
     */
    String buildDialog(List<Log> messages) {
        String chatId = messages.stream()
                .map(Log::getChatId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        Map<Integer, Log> byMessageId = new HashMap<>();
        for (Log message : messages) {
            if (Objects.nonNull(message.getMessageId())) {
                byMessageId.putIfAbsent(message.getMessageId(), message);
            }
        }

        Set<String> userIds = messages.stream()
                .map(Log::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Integer, Log> replyTargets = new HashMap<>();
        Set<Integer> checkedReplies = new HashSet<>();
        for (Log message : messages) {
            Integer replyId = message.getReplyToMessageId();
            if (Objects.isNull(replyId) || !checkedReplies.add(replyId)) {
                continue;
            }
            Log target = byMessageId.get(replyId);
            if (Objects.isNull(target) && Objects.nonNull(chatId)) {
                target = logRepo.findFirstByChatIdAndMessageId(chatId, replyId).orElse(null);
            }
            if (Objects.nonNull(target)) {
                replyTargets.put(replyId, target);
                if (Objects.nonNull(target.getUserId())) {
                    userIds.add(target.getUserId());
                }
            }
        }

        Map<String, String> names = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (UserNameDto user : logRepo.findNamesByIds(userIds)) {
                names.put(user.getId(), user.getName());
            }
        }
        Map<String, Integer> numbers = new LinkedHashMap<>();
        for (Log message : messages) {
            if (Objects.nonNull(message.getUserId())) {
                numbers.putIfAbsent(message.getUserId(), numbers.size() + 1);
            }
        }
        List<String> lines = new ArrayList<>();
        for (Log message : messages) {
            String text = Objects.toString(message.getText(), "").replaceAll("\\s+", " ").trim();
            if (text.isEmpty()) {
                continue;
            }
            if (text.length() > maxMessageChars) {
                text = text.substring(0, maxMessageChars) + "…";
            }
            String author;
            if (Objects.isNull(message.getUserId())) {
                author = "кто-то";
            } else {
                author = names.getOrDefault(message.getUserId(), message.getUserId())
                        + " [" + numbers.get(message.getUserId()) + "]";
            }
            String reply = "";
            if (Objects.nonNull(message.getReplyToMessageId())) {
                Log target = replyTargets.get(message.getReplyToMessageId());
                if (Objects.isNull(target)) {
                    reply = "[в ответ на сообщение #" + message.getReplyToMessageId() + "] ";
                } else {
                    String targetAuthor = Objects.isNull(target.getUserId())
                            ? "кто-то"
                            : names.getOrDefault(target.getUserId(), target.getUserId());
                    String targetText = Objects.toString(target.getText(), "")
                            .replaceAll("\\s+", " ").trim();
                    if (targetText.isEmpty()) {
                        targetText = "<вложение>";
                    }
                    if (targetText.length() > maxMessageChars) {
                        targetText = targetText.substring(0, maxMessageChars) + "…";
                    }
                    reply = "[в ответ на " + targetAuthor + ": " + targetText + "] ";
                }
            }
            lines.add(author + ": " + reply + text);
        }
        return capLines(lines);
    }

    /** Если переписка не влезает в бюджет символов — берём равномерную выборку. */
    String capLines(List<String> lines) {
        if (lines.isEmpty()) {
            return "";
        }
        long total = lines.stream().mapToLong(line -> line.length() + 1L).sum();
        if (total <= maxInputChars) {
            return String.join("\n", lines);
        }
        int keep = Math.max(1, (int) Math.floor(lines.size() * (double) maxInputChars / total));
        double step = (double) lines.size() / keep;
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < keep; i++) {
            int index = Math.min(lines.size() - 1, (int) Math.floor(i * step));
            builder.append(lines.get(index)).append('\n');
        }
        String result = builder.toString();
        return result.length() > maxInputChars ? result.substring(0, maxInputChars) : result;
    }

    private String askModel(String chatId, LocalDate day, String dialog, int messageCount) {
        String userPrompt = "Дата: " + day + ". Сообщений: " + messageCount + ".\n"
                + "Переписка (каждая строка — «автор [номер]: сообщение»). "
                + "Номера в квадратных скобках — разные люди; не путай тёзок и не выводи номера в ответе.\n"
                + "Если строка содержит «[в ответ на автор: …]» — это ответ на конкретное сообщение, "
                + "учитывай диалог и не считай строки монологами.\n"
                + dialog;
        ModelAnswer answer = request(chatId, userPrompt);
        if (answer == null || answer.content == null || answer.content.isBlank()) {
            return null;
        }
        if ("length".equals(answer.finishReason)) {
            // max_tokens мы не передаём — это уже собственный предел модели.
            // Обрывок на полуслове в чат не отправляем.
            log.warn("summary: чат {} — модель оборвала ответ на своём пределе, отбрасываю хвост", chatId);
            return stripAuthorTags(trimIncomplete(answer.content));
        }
        return stripAuthorTags(answer.content);
    }

    /** Запрос к DeepSeek без ограничения max_tokens: модель сама решает, где закончить. */
    private ModelAnswer request(String chatId, String userPrompt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt()),
                Map.of("role", "user", "content", userPrompt)));
        payload.put("temperature", temperature);
        payload.put("stream", false);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restTemplate.postForObject(
                    baseUrl + "/chat/completions", new HttpEntity<>(payload, headers), Map.class);
            logUsage(chatId, response);
            String content = extractContent(response);
            String finish = finishReason(response);
            if (Objects.isNull(content) || content.isBlank()) {
                // Частая причина: модель с размышлениями потратила весь max_tokens на
                // reasoning_content и вернула пустой content (finish_reason=length).
                log.warn("summary: чат {} — пустой ответ модели (finish_reason={}, reasoning_tokens={})",
                        chatId, finish, reasoningTokens(response));
            }
            return new ModelAnswer(content, finish);
        } catch (HttpStatusCodeException e) {
            // 401/402/429 — ключ, баланс или лимит: повторять бессмысленно, только сообщаем.
            log.warn("summary: чат {} — DeepSeek ответил {}: {}",
                    chatId, e.getRawStatusCode(), shortBody(e.getResponseBodyAsString()));
            return null;
        } catch (Exception e) {
            log.warn("summary: чат {} — ошибка запроса к DeepSeek: {}", chatId, e.getMessage());
            return null;
        }
    }

    /** Ответ модели и причина остановки: stop — норма, length — предел самой модели. */
    private static final class ModelAnswer {
        private final String content;
        private final String finishReason;

        private ModelAnswer(String content, String finishReason) {
            this.content = content;
            this.finishReason = finishReason;
        }
    }

    @SuppressWarnings("unchecked")
    private String extractContent(Map<String, Object> response) {
        if (Objects.isNull(response)) {
            return null;
        }
        Object choices = response.get("choices");
        if (!(choices instanceof List) || ((List<?>) choices).isEmpty()) {
            return null;
        }
        Object first = ((List<?>) choices).get(0);
        if (!(first instanceof Map)) {
            return null;
        }
        Object message = ((Map<String, Object>) first).get("message");
        if (!(message instanceof Map)) {
            return null;
        }
        Object content = ((Map<String, Object>) message).get("content");
        return Objects.isNull(content) ? null : content.toString().trim();
    }

    @SuppressWarnings("unchecked")
    private void logUsage(String chatId, Map<String, Object> response) {
        if (Objects.isNull(response) || !(response.get("usage") instanceof Map)) {
            return;
        }
        Map<String, Object> usage = (Map<String, Object>) response.get("usage");
        long input = asLong(usage.get("prompt_tokens"));
        long output = asLong(usage.get("completion_tokens"));
        double cost = (input * PRICE_INPUT + output * PRICE_OUTPUT) / 1_000_000d;
        log.info("summary: чат {} — токены in={} out={}, finish={}, примерно ${}", chatId, input, output,
                finishReason(response), String.format("%.5f", cost));
    }

    private long asLong(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    /** Причина остановки генерации: stop — норма, length — упёрлись в max_tokens. */
    @SuppressWarnings("unchecked")
    private String finishReason(Map<String, Object> response) {
        if (Objects.isNull(response) || !(response.get("choices") instanceof List)) {
            return "?";
        }
        List<?> choices = (List<?>) response.get("choices");
        if (choices.isEmpty() || !(choices.get(0) instanceof Map)) {
            return "?";
        }
        Object reason = ((Map<String, Object>) choices.get(0)).get("finish_reason");
        return Objects.isNull(reason) ? "?" : reason.toString();
    }

    /** Сколько токенов модель потратила на «размышления» — их тоже оплачиваем как выход. */
    @SuppressWarnings("unchecked")
    private long reasoningTokens(Map<String, Object> response) {
        if (Objects.isNull(response) || !(response.get("usage") instanceof Map)) {
            return 0L;
        }
        Map<String, Object> usage = (Map<String, Object>) response.get("usage");
        if (!(usage.get("completion_tokens_details") instanceof Map)) {
            return 0L;
        }
        Map<String, Object> details = (Map<String, Object>) usage.get("completion_tokens_details");
        return asLong(details.get("reasoning_tokens"));
    }

    /** Промпт ехидного саммари; форма подачи выбирается случайно. */
    String systemPrompt() {
        String format = SARCASTIC_FORMATS[ThreadLocalRandom.current().nextInt(SARCASTIC_FORMATS.length)];
        String formatNote = format.isEmpty()
                ? ""
                : "Сегодняшняя форма подачи — «" + format
                        + "»: выдерживай её, но факты и конкретные действия не искажай.";
        return SYSTEM_PROMPT_SARCASTIC.formatted(formatNote).trim();
    }

    /** Готовое сообщение (или несколько, если текст не влез в лимит Telegram). */
    List<String> compose(LocalDate day, String summary) {
        String date = day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));
        String header = "🤡 Дневник чата за " + date;
        return splitMessage(header + "\n" + summary.trim());
    }

    /**
     * Telegram не принимает сообщения длиннее 4000 знаков. Режем по строкам, а не посреди
     * слова: лучше два сообщения, чем обрубок с многоточием.
     */
    List<String> splitMessage(String text) {
        if (text.length() <= TELEGRAM_MESSAGE_LIMIT) {
            return List.of(text);
        }
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            if (part.length() == TELEGRAM_MESSAGE_LIMIT) {
                parts.add(part.toString());
                part.setLength(0);
            }
            if (part.length() == 0) {
                while (line.length() > TELEGRAM_MESSAGE_LIMIT) {
                    parts.add(line.substring(0, TELEGRAM_MESSAGE_LIMIT));
                    line = line.substring(TELEGRAM_MESSAGE_LIMIT);
                }
                part.append(line);
                continue;
            }
            int room = TELEGRAM_MESSAGE_LIMIT - part.length() - 1;
            if (line.length() <= room) {
                part.append('\n').append(line);
                continue;
            }
            if (room > 0) {
                part.append('\n').append(line, 0, room);
            }
            parts.add(part.toString());
            part.setLength(0);
            line = line.substring(Math.max(room, 0));
            while (line.length() > TELEGRAM_MESSAGE_LIMIT) {
                parts.add(line.substring(0, TELEGRAM_MESSAGE_LIMIT));
                line = line.substring(TELEGRAM_MESSAGE_LIMIT);
            }
            part.append(line);
        }
        if (part.length() > 0) {
            parts.add(part.toString());
        }
        return parts;
    }

    /** Убирает недописанный хвост, если ответ всё-таки оборвался по лимиту токенов. */
    String trimIncomplete(String text) {
        String trimmed = Objects.toString(text, "").trim();
        if (trimmed.isEmpty() || trimmed.matches("(?s).*[.!?…»)\\]\"']$")) {
            return trimmed;
        }
        int end = Math.max(
                Math.max(trimmed.lastIndexOf('.'), trimmed.lastIndexOf('!')),
                Math.max(trimmed.lastIndexOf('?'), trimmed.lastIndexOf('…')));
        if (end > 0) {
            return trimmed.substring(0, end + 1).trim();
        }
        int lineBreak = trimmed.lastIndexOf('\n');
        return lineBreak > 0 ? trimmed.substring(0, lineBreak).trim() : trimmed;
    }

    /** Модель иногда повторяет служебные номера авторов — в самом саммари они не нужны. */
    String stripAuthorTags(String text) {
        return Objects.toString(text, "").replaceAll("\\s*\\[\\d+]", "").trim();
    }

    private boolean isDisabled() {
        return Objects.isNull(apiKey) || apiKey.isBlank();
    }

    private boolean alreadySummarized(String chatId, LocalDate day) {
        ChatSettings setting = chatSettingsRepo.findFirstByChatIdAndSettingName(chatId, LAST_DATE_SETTING);
        return Objects.nonNull(setting) && day.toString().equals(setting.getSettingValue());
    }

    /**
     * id сообщений прошлого саммари за этот же день: сначала из настроек, а если их там
     * ещё нет (саммари отправлено старой версией) — ищем по заголовку в истории бота.
     */
    private List<Integer> previousSummaryIds(String chatId, LocalDate day) {
        List<Integer> ids = new ArrayList<>();
        ChatSettings saved = chatSettingsRepo.findFirstByChatIdAndSettingName(chatId, LAST_MESSAGE_SETTING);
        if (alreadySummarized(chatId, day) && Objects.nonNull(saved)
                && Objects.nonNull(saved.getSettingValue()) && !saved.getSettingValue().isBlank()) {
            for (String raw : saved.getSettingValue().split(",")) {
                try {
                    ids.add(Integer.valueOf(raw.trim()));
                } catch (NumberFormatException e) {
                    log.warn("summary: чат {} — не разобрал id прошлого саммари: {}", chatId, raw);
                }
            }
            if (!ids.isEmpty()) {
                return ids;
            }
        }
        String date = day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));
        for (Log message : logRepo.findSummaryMessages(chatId,
                "🤡 Дневник чата за " + date + "%", "📊 Саммари за " + date + "%")) {
            if (Objects.nonNull(message.getMessageId())) {
                ids.add(message.getMessageId());
            }
        }
        return ids;
    }

    private void deleteMessages(String chatId, List<Integer> messageIds) {
        if (messageIds.isEmpty()) {
            return;
        }
        Long chat = parseChatId(chatId);
        if (Objects.isNull(chat)) {
            return;
        }
        for (Integer messageId : messageIds) {
            messageExecutor.deleteMessage(chat, messageId);
        }
    }

    private Long parseChatId(String chatId) {
        try {
            return Long.valueOf(chatId);
        } catch (NumberFormatException e) {
            log.warn("summary: чат {} — id не число, старые сообщения не удалить", chatId);
            return null;
        }
    }

    private void markSummarized(String chatId, LocalDate day, List<Integer> messageIds) {
        saveSetting(chatId, LAST_DATE_SETTING, day.toString());
        if (!messageIds.isEmpty()) {
            saveSetting(chatId, LAST_MESSAGE_SETTING,
                    messageIds.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }
    }

    private void saveSetting(String chatId, String name, String value) {
        ChatSettings setting = chatSettingsRepo.findFirstByChatIdAndSettingName(chatId, name);
        if (Objects.isNull(setting)) {
            setting = new ChatSettings();
            setting.setChatId(chatId);
            setting.setSettingName(name);
        }
        setting.setSettingValue(value);
        chatSettingsRepo.save(setting);
    }

    /** Дата последнего саммари для страницы настроек чата. */
    public String lastSummaryDate(String chatId) {
        ChatSettings setting = chatSettingsRepo.findFirstByChatIdAndSettingName(chatId, LAST_DATE_SETTING);
        return Objects.isNull(setting) ? null : setting.getSettingValue();
    }

    private String shortBody(String body) {
        if (Objects.isNull(body)) {
            return "";
        }
        return body.length() > 300 ? body.substring(0, 300) : body;
    }
}
