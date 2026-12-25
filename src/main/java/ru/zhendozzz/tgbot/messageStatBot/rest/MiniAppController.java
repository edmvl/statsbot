package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatMessageDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatViewDto;
import ru.zhendozzz.tgbot.messageStatBot.config.AdminAuthGuard;
import ru.zhendozzz.tgbot.messageStatBot.dto.TripViewDto;
import ru.zhendozzz.tgbot.messageStatBot.entity.FeedBack;
import ru.zhendozzz.tgbot.messageStatBot.entity.FeedBackChat;
import ru.zhendozzz.tgbot.messageStatBot.entity.Log;
import ru.zhendozzz.tgbot.messageStatBot.entity.TgUser;
import ru.zhendozzz.tgbot.messageStatBot.repo.RatingRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.UserNameHistoryRepo;
import ru.zhendozzz.tgbot.messageStatBot.repo.UserRepo;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.service.FeedbackService;
import ru.zhendozzz.tgbot.messageStatBot.service.AdsService;
import ru.zhendozzz.tgbot.messageStatBot.service.ChatInviteService;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.FileLoaderService;
import ru.zhendozzz.tgbot.messageStatBot.service.InterestedService;
import ru.zhendozzz.tgbot.messageStatBot.service.LogService;
import ru.zhendozzz.tgbot.messageStatBot.service.SettingsService;
import ru.zhendozzz.tgbot.messageStatBot.service.TripService;
import ru.zhendozzz.tgbot.messageStatBot.util.AccessConstants;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.AdStatus;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.TripPoint;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.QueryParam;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Controller
@RequestMapping("/app")
public class MiniAppController {

    /** Даты на странице поездок показываем по-русски («15 октября 2026, 14:30»). */
    private static final Locale RU_LOCALE = Locale.forLanguageTag("ru");

    /** Размер страницы по умолчанию и предел, который нельзя превысить параметром {@code count}. */
    private static final int DEFAULT_PAGE_SIZE = 30;
    private static final int MAX_PAGE_SIZE = 100;
    /** Предел номера страницы: не даёт offset'у выйти за int и обойти limit запроса. */
    private static final int MAX_PAGE = 100_000;

    private final TripService tripService;
    private final FeedbackService feedbackService;
    private final FileLoaderService fileLoaderService;
    private final LogService logService;
    private final InterestedService interestedService;
    private final SettingsService settingsService;
    private final RatingRepo ratingRepo;
    private final UserRepo userRepo;
    private final UserNameHistoryRepo userNameHistoryRepo;
    private final CurrentUserService currentUserService;
    private final AdminAuthGuard adminAuthGuard;
    private final MessageExecutor messageExecutor;
    private final ChatInviteService chatInviteService;

    public MiniAppController(
            TripService tripService,
            FeedbackService feedbackService, FileLoaderService fileLoaderService,
            LogService logService, InterestedService interestedService,
            SettingsService settingsService, RatingRepo ratingRepo, UserRepo userRepo,
            UserNameHistoryRepo userNameHistoryRepo,
            CurrentUserService currentUserService, AdminAuthGuard adminAuthGuard,
            MessageExecutor messageExecutor, ChatInviteService chatInviteService
    ) {
        this.tripService = tripService;
        this.feedbackService = feedbackService;
        this.fileLoaderService = fileLoaderService;
        this.logService = logService;
        this.interestedService = interestedService;
        this.settingsService = settingsService;
        this.ratingRepo = ratingRepo;
        this.userRepo = userRepo;
        this.userNameHistoryRepo = userNameHistoryRepo;
        this.currentUserService = currentUserService;
        this.adminAuthGuard = adminAuthGuard;
        this.messageExecutor = messageExecutor;
        this.chatInviteService = chatInviteService;
    }

    @GetMapping("")
    public String index(HttpServletRequest request, Model model) {
        Long userId = currentUserService.id(request);
        boolean superAdmin = currentUserService.isSuperAdmin(request);
        boolean adminAccess = superAdmin || settingsService.isAdminOfAnyChat(userId);
        model.addAttribute("adminAccess", adminAccess);
        model.addAttribute("superAdmin", superAdmin);
        model.addAttribute("tripAdmin", isTripAdmin(userId));
        model.addAttribute("superAdminId", AccessConstants.SUPER_ADMIN_ID);
        return "index";
    }

    /** Супер-админ или администратор канала поездок (там живут обращения и баны). */
    private boolean isTripAdmin(Long userId) {
        if (userId == null) {
            return false;
        }
        if (AccessConstants.SUPER_ADMIN_ID.equals(userId)) {
            return true;
        }
        String tripChatId = settingsService.findTripChannelId();
        return tripChatId != null && settingsService.isUserAdmin(tripChatId, userId);
    }

    /**
     * Права текущего пользователя для клиентской части главной страницы.
     *
     * <p>Первый запрос страницы может прийти без cookie с Telegram {@code initData},
     * поэтому меню дополнительно раскрывается на клиенте: {@code initData} можно
     * передать в заголовке {@code X-Telegram-Init-Data} и проверить подпись здесь.</p>
     */
    @GetMapping("/access")
    @ResponseBody
    public Map<String, Boolean> access(HttpServletRequest request) {
        Long userId = currentUserService.id(request);
        Map<String, Boolean> result = new HashMap<>();
        result.put("superAdmin", userId != null && AccessConstants.SUPER_ADMIN_ID.equals(userId));
        result.put("chatAdmin", userId != null && settingsService.isAdminOfAnyChat(userId));
        result.put("tripAdmin", isTripAdmin(userId));
        return result;
    }

    @GetMapping("/chat/{chatId}")
    public String tripView(
            @PathVariable String chatId,
            @QueryParam("page") String page,
            @QueryParam("count") String count,
            @QueryParam("message") String message,
            Model model
    ) {
        int currentPage = parsePage(page);
        int cnt = parseCount(count);
        Long focusLogId = parseNumeric(message);
        Log focus = focusLogId == null ? null : logService.findLogById(focusLogId);
        if (focus != null && chatId.equals(focus.getChatId()) && focus.getDateTime() != null) {
            long newer = logService.countNewerMessages(chatId, focus.getDateTime(), focus.getId());
            currentPage = (int) (newer / cnt);
            model.addAttribute("focusLogId", focus.getId());
        }
        List<ChatMessageDto> messages = logService.findByChatId(chatId, currentPage, cnt);
        model.addAttribute("messages", messages);
        model.addAttribute("edits", logService.findEdits(messages.stream()
                .map(ChatMessageDto::getId)
                .filter(Objects::nonNull)
                .toList()));
        model.addAttribute("currentPage", currentPage);
        model.addAttribute("count", cnt);
        model.addAttribute("chatId", chatId);
        model.addAttribute("chatName", logService.findChatName(chatId));
        model.addAttribute("nextPage", currentPage + 1);
        model.addAttribute("prevPage", Math.max(currentPage - 1, 0));
        return "chat";
    }

    /**
     * Бан пользователя в чате по кнопке из истории сообщений.
     *
     * <p>Доступ уже проверен {@code ChatAdminAuthInterceptor}: сюда попадает только
     * супер-админ или администратор этого чата.</p>
     */
    @PostMapping("/chat/{chatId}/ban")
    public String banUser(
            @PathVariable String chatId,
            @RequestParam("userId") String userId,
            @RequestParam(value = "page", required = false) String page,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        Long adminId = currentUserService.id(request);
        if (adminId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        Long chat = parseNumeric(chatId);
        Long target = parseNumeric(userId);
        if (chat == null || target == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_BAD_REQUEST, "Некорректный пользователь");
            return null;
        }
        if (target.equals(adminId) || AccessConstants.SUPER_ADMIN_ID.equals(target)) {
            httpServletResponse.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Этого пользователя нельзя заблокировать");
            return null;
        }

        messageExecutor.banUser(chat, target);
        String text = "🚫 Пользователь " + userLabel(target) + " заблокирован в чате администратором.";
        messageExecutor.sendMessage(chatId, text);

        String redirect = "/app/chat/" + chatId;
        if (page != null && !page.trim().isEmpty()) {
            redirect += "?page=" + java.net.URLEncoder.encode(page.trim(), java.nio.charset.StandardCharsets.UTF_8);
        }
        httpServletResponse.sendRedirect(redirect);
        return null;
    }

    private Long parseNumeric(String value) {
        if (Objects.isNull(value)) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Размер страницы Mini App ограничен сверху: {@code ?count=50000} поднимал из базы
     * десятки тысяч строк с текстами и раздувал кучу на один запрос.
     */
    static int parseCount(String value) {
        Integer parsed = parseInt(value);
        if (Objects.isNull(parsed) || parsed <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(parsed, MAX_PAGE_SIZE);
    }

    /** Номер страницы не может быть отрицательным или настолько большим, чтобы offset переполнился. */
    static int parsePage(String value) {
        Integer parsed = parseInt(value);
        if (Objects.isNull(parsed) || parsed < 0) {
            return 0;
        }
        return Math.min(parsed, MAX_PAGE);
    }

    private static Integer parseInt(String value) {
        if (Objects.isNull(value)) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Имя пользователя для сообщения в чат: «Иван Петров (@ivan)» или id. */
    private String userLabel(Long userId) {
        return userRepo.findById(String.valueOf(userId))
                .map(user -> {
                    String name = (Objects.toString(user.getFirstName(), "") + " "
                            + Objects.toString(user.getLastName(), "")).trim();
                    String userName = user.getUserName();
                    if (!name.isEmpty() && userName != null && !userName.isEmpty()) {
                        return name + " (@" + userName + ")";
                    }
                    if (!name.isEmpty()) {
                        return name;
                    }
                    return userName != null && !userName.isEmpty() ? "@" + userName : String.valueOf(userId);
                })
                .orElse(String.valueOf(userId));
    }

    /**
     * Страница отзывов о пользователе: его данные, история их изменений и отзывы авторов.
     */
    @GetMapping("/reviews/{userId}")
    public String userReviews(@PathVariable("userId") String userId, Model model) {
        TgUser user = userRepo.findById(userId).orElse(null);
        model.addAttribute("driver", user);
        model.addAttribute("driverId", userId);
        model.addAttribute("reviews", ratingRepo.findDriverReviews(userId));
        model.addAttribute("history", userNameHistoryRepo.findByUserIdOrderByChangedAtDesc(userId));
        String tripChatId = settingsService.findTripChannelId();
        model.addAttribute("inviter", chatInviteService.findInviter(tripChatId, userId));
        model.addAttribute("invited", chatInviteService.findInvitees(tripChatId, userId));
        return "driver-reviews";
    }

    /**
     * Страница подписок ({@code interested}): кто на кого подписан, сгруппировано
     * по подписавшемуся.
     */
    @GetMapping("/subscriptions")
    public String subscriptions(Model model) {
        model.addAttribute("groups", interestedService.findAllGroupedBySubscriber());
        return "subscriptions";
    }

    /**
     * Личные подписки пользователя: на кого подписан он сам, с возможностью отписаться.
     * Пользователь берётся из подписанного Telegram initData.
     */
    @GetMapping("/my-subscriptions")
    public String mySubscriptions(HttpServletRequest request, Model model) {
        String userId = currentUserService.idAsString(request);
        model.addAttribute("currentUserId", userId);
        model.addAttribute("subscriptions", interestedService.findBySubscriber(userId));
        return "my-subscriptions";
    }

    /** Отписка от автора публикаций. */
    @PostMapping("/my-subscriptions")
    public String unsubscribe(
            @RequestParam("interestId") String interestId,
            @RequestParam(value = "chatId", required = false) String chatId,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        String userId = currentUserService.idAsString(request);
        if (userId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        interestedService.unsubscribe(userId, chatId, interestId);
        httpServletResponse.sendRedirect("/app/my-subscriptions");
        return "my-subscriptions";
    }

    /** Добавление подписки на пользователя из канала поездок. */
    @PostMapping("/my-subscriptions/add")
    public String addSubscription(
            @RequestParam("interestId") String interestId,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse,
            RedirectAttributes redirectAttributes
    ) throws IOException {
        String userId = currentUserService.idAsString(request);
        if (userId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        String targetUserId = interestId == null ? "" : interestId.trim();
        if (targetUserId.isEmpty() || !userRepo.existsById(targetUserId)) {
            redirectAttributes.addFlashAttribute("subscriptionError", "Пользователь не найден.");
            return "redirect:/app/my-subscriptions";
        }
        if (targetUserId.equals(userId)) {
            redirectAttributes.addFlashAttribute("subscriptionError", "Нельзя подписаться на себя.");
            return "redirect:/app/my-subscriptions";
        }
        String chatId = settingsService.findTripChannelId();
        if (chatId == null) {
            redirectAttributes.addFlashAttribute("subscriptionError",
                    "Не настроен канал поездок — подписка недоступна.");
            return "redirect:/app/my-subscriptions";
        }
        interestedService.subscribe(userId, chatId, targetUserId);
        redirectAttributes.addFlashAttribute("subscriptionSuccess", "Подписка добавлена.");
        return "redirect:/app/my-subscriptions";
    }

    @GetMapping("/chats")
    public String chatsView(HttpServletRequest request, Model model) {
        boolean superAdmin = currentUserService.isSuperAdmin(request);
        List<ChatViewDto> chats = logService.getAllChats();
        if (!superAdmin) {
            Set<String> adminChatIds = new HashSet<>(
                    settingsService.findAdminChatIds(currentUserService.id(request)));
            chats = chats.stream()
                    .filter(chat -> adminChatIds.contains(chat.getChatId()))
                    .toList();
        }
        model.addAttribute("chats", chats);
        model.addAttribute("superAdmin", superAdmin);
        return "chats";
    }

    @GetMapping("/trips")
    public String trips(
            @QueryParam("page") String page,
            @QueryParam("count") String count,
            @QueryParam("dateFrom") String dateFrom,
            @QueryParam("dateTo") String dateTo,
            @QueryParam("from") String from,
            @QueryParam("to") String to,
            @QueryParam("hideSeekers") String hideSeekers,
            @QueryParam("author") String author,
            @QueryParam("text") String text,
            HttpServletRequest request,
            Model model
    ) {
        int currentPage = parsePage(page);
        int cnt = parseCount(count);
        String selectedFrom = defaultValue(from).trim();
        String selectedTo = defaultValue(to).trim();
        boolean hide = "true".equalsIgnoreCase(defaultValue(hideSeekers))
                || "on".equalsIgnoreCase(defaultValue(hideSeekers));
        List<TripViewDto> tripList = tripService.getTripList(
                currentPage * cnt,
                cnt,
                parseDateStart(dateFrom),
                parseDateEnd(dateTo),
                selectedFrom,
                selectedTo,
                hide,
                author,
                text
        );
        model.addAttribute("currentPage", currentPage);
        model.addAttribute("count", cnt);
        model.addAttribute("nextPage", currentPage + 1);
        model.addAttribute("prevPage", Math.max(currentPage - 1, 0));
        model.addAttribute("tripList", tripList);
        model.addAttribute("from", selectedFrom);
        model.addAttribute("to", selectedTo);
        model.addAttribute("hideSeekers", hide);
        String tripChatId = settingsService.findTripChannelId();
        model.addAttribute("tripChatId", tripChatId);
        model.addAttribute("tripTelegramChatId", telegramChatId(tripChatId));
        List<String> points = tripPoints();
        model.addAttribute("fromPoints", points);
        model.addAttribute("toPoints", points);
        model.addAttribute("edits", logService.findEdits(tripList.stream()
                .map(TripViewDto::getLogId)
                .filter(Objects::nonNull)
                .toList()));
        model.addAttribute("dateFrom", defaultValue(dateFrom));
        model.addAttribute("dateTo", defaultValue(dateTo));
        model.addAttribute("author", defaultValue(author));
        model.addAttribute("text", defaultValue(text));
        model.addAttribute("ruLocale", RU_LOCALE);
        model.addAttribute("currentUserId", currentUserService.idAsString(request));
        return "trips";
    }

    private List<String> tripPoints() {
        Set<String> points = new LinkedHashSet<>(TripPoint.defaultLabels());
        points.addAll(logService.findTripFromPoints());
        points.addAll(logService.findTripToPoints());
        return new ArrayList<>(points);
    }

    /** Внутренний id супергруппы для ссылки t.me/c/{id}/{messageId}. */
    private String telegramChatId(String chatId) {
        if (chatId == null) {
            return null;
        }
        String value = chatId.trim();
        return value.startsWith("-100") && value.length() > 4 ? value.substring(4) : null;
    }

    private LocalDateTime parseDateStart(String value) {
        LocalDate date = parseDate(value);
        return date == null ? null : date.atStartOfDay();
    }

    private LocalDateTime parseDateEnd(String value) {
        LocalDate date = parseDate(value);
        return date == null ? null : date.atTime(23, 59, 59);
    }

    private LocalDate parseDate(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private String defaultValue(String value) {
        return value == null ? "" : value;
    }

    @PostMapping("/trips")
    public String tripsAdd(
            @RequestParam("userId") String reviewedUserId,
            @RequestParam(value = "rating", required = false) String rating,
            @RequestParam(value = "comment", required = false) String comment,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse,
            RedirectAttributes redirectAttributes) throws IOException {
        // Автора отзыва берём только из подписанного Telegram initData, а не из формы.
        String reviewerId = currentUserService.idAsString(request);
        int stars = parseStars(rating);
        if (reviewerId == null || stars == 0) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        if (reviewerId.equals(reviewedUserId.trim())) {
            redirectAttributes.addFlashAttribute("reviewError", "Нельзя оставить отзыв о себе.");
            return "redirect:/app/trips";
        }
        boolean saved = tripService.addRating(reviewedUserId.trim(), reviewerId, String.valueOf(stars), truncate(comment, 255));
        if (!saved) {
            redirectAttributes.addFlashAttribute("reviewError", "Нельзя оставить отзыв о себе.");
        }
        return "redirect:/app/trips";
    }

    private int parseStars(String rating) {
        if (Objects.isNull(rating)) {
            return 0;
        }
        try {
            int stars = Integer.parseInt(rating.trim());
            return (stars >= 1 && stars <= 5) ? stars : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String truncate(String value, int max) {
        if (Objects.isNull(value)) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    /**
     * Список id авторов публикаций, на которых подписан пользователь в канале поездок.
     * Используется формой просмотра поездок для начального состояния переключателей.
     */
    @GetMapping("/interested")
    @ResponseBody
    public List<String> getInterested(HttpServletRequest request) {
        String userId = currentUserService.idAsString(request);
        String chatId = settingsService.findTripChannelId();
        if (userId == null || chatId == null) {
            return Collections.emptyList();
        }
        return interestedService.findSubscribedInterestIds(userId, chatId);
    }

    /**
     * Подписка/отписка от автора публикации. Пользователь берётся из подписанного
     * Telegram initData, {@code interestId} — id автора публикации.
     */
    @PostMapping("/interested")
    @ResponseBody
    public Map<String, Object> updateInterested(
            @RequestParam("interestId") String interestId,
            @RequestParam("subscribed") boolean subscribed,
            HttpServletRequest request
    ) {
        Map<String, Object> result = new HashMap<>();
        String userId = currentUserService.idAsString(request);
        String chatId = settingsService.findTripChannelId();
        if (userId == null) {
            result.put("success", false);
            result.put("message", "Откройте приложение через Telegram");
            return result;
        }
        if (chatId == null || interestId.trim().isEmpty()) {
            result.put("success", false);
            return result;
        }
        if (subscribed) {
            interestedService.subscribe(userId, chatId, interestId.trim());
        } else {
            interestedService.unsubscribe(userId, chatId, interestId.trim());
        }
        result.put("success", true);
        result.put("subscribed", subscribed);
        return result;
    }

    @GetMapping("/feedback")
    public String feedback(Model model) {
        return "feedback";
    }

    @GetMapping("/ads")
    public String ads(Model model) {
        model.addAttribute("chats", chatsWithAdsEnabled());
        model.addAttribute("starsPerDay", AdStatus.STARS_PER_DAY);
        return "ads";
    }

    /**
     * Страница предложения рекламы: пользователь заполняет форму, а после
     * одобрения супер-админом оплачивает показ звёздами. Реклама доступна
     * только для чатов с включённой настройкой «Показывать рекламу».
     */
    @GetMapping("/ad-proposal")
    public String adProposal(Model model) {
        model.addAttribute("chats", chatsWithAdsEnabled());
        model.addAttribute("starsPerDay", AdStatus.STARS_PER_DAY);
        model.addAttribute("maxDays", AdStatus.MAX_DAYS);
        model.addAttribute("maxFiles", AdsService.MAX_FILES);
        return "ad-proposal";
    }

    /** Чаты, в которых включена настройка «Показывать рекламу». */
    private List<ChatViewDto> chatsWithAdsEnabled() {
        return logService.getAllChats().stream()
                .filter(chat -> settingsService.isEnabled(chat.getChatId(), ChatSettingConstants.ENABLE_ADS))
                .toList();
    }

    @GetMapping("/feedback-chat/{id}")
    public String feedbackChat(
            Model model,
            @PathVariable("id") Long feedbackId,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        FeedBack feedback = feedbackService.findFeedbackOrNull(feedbackId);
        if (feedback == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_NOT_FOUND, "Обращение не найдено");
            return null;
        }
        // Ссылку из чата обычно открывают в обычном браузере — там нет Telegram initData.
        // Просмотр открыт всем, поэтому страницу отдаём и без авторизации, но без действий:
        // кнопки всё равно отрисуются только автору и админу.
        String userId = currentUserService.idAsString(request);
        boolean authenticated = userId != null;
        boolean admin = authenticated && adminAuthGuard.isTripAdmin(request);
        boolean owner = authenticated && userId.equals(feedback.getUserId());
        boolean banned = feedbackService.isBannedByFeedback(feedbackId);
        boolean target = authenticated && Objects.nonNull(feedback.getTargetUserId())
                && feedback.getTargetUserId().equals(userId);

        List<FeedBackChat> feedBackChatList = feedbackService.findChatByFeedbackId(feedbackId);
        model.addAttribute("feedBackChatList", feedBackChatList);
        model.addAttribute("feedback", feedback);
        model.addAttribute("files", fileLoaderService.getFiles(feedbackId));
        model.addAttribute("commentFiles", commentFiles(feedBackChatList));
        model.addAttribute("banned", banned);
        model.addAttribute("authenticated", authenticated);
        model.addAttribute("isAdmin", admin);
        model.addAttribute("isOwner", owner);
        model.addAttribute("isTarget", target);
        model.addAttribute("canReply", admin || owner);
        // Указать, на кого обращение, могут автор и админ; после блокировки — уже нет.
        model.addAttribute("canEditTarget", (admin || owner) && !banned);
        return "feedback-chat";
    }

    private Map<Long, List<String>> commentFiles(List<FeedBackChat> comments) {
        Map<Long, List<String>> files = new HashMap<>();
        comments.forEach(comment -> files.put(comment.getId(), feedbackService.findCommentFiles(comment.getId())));
        return files;
    }

    /** Указать, на кого обращение: автор обращения или администратор. */
    @PostMapping("/feedback-chat/{id}/target")
    public String updateFeedbackTarget(
            @PathVariable("id") Long feedbackId,
            @RequestParam(value = "targetUserId", required = false) String targetUserId,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        String userId = currentUserService.idAsString(request);
        if (userId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        boolean admin = adminAuthGuard.isTripAdmin(request);
        try {
            feedbackService.updateTargetUser(feedbackId, targetUserId, userId, admin);
        } catch (IllegalArgumentException e) {
            httpServletResponse.sendError(HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
            return null;
        } catch (IllegalStateException e) {
            httpServletResponse.sendError(HttpServletResponse.SC_CONFLICT, e.getMessage());
            return null;
        }
        httpServletResponse.sendRedirect("/app/feedback-chat/" + feedbackId);
        return null;
    }

    /** Админ добавляет или меняет телефон и номер машины в обращении. */
    @PostMapping("/feedback-chat/{id}/contacts")
    public String updateFeedbackContacts(
            @PathVariable("id") Long feedbackId,
            @RequestParam(value = "phone", required = false) String phone,
            @RequestParam(value = "carNumber", required = false) String carNumber,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        if (!adminAuthGuard.allow(request, httpServletResponse, true)) {
            return null;
        }
        try {
            feedbackService.updateContacts(feedbackId, phone, carNumber);
        } catch (IllegalArgumentException e) {
            httpServletResponse.sendError(HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
            return null;
        }
        httpServletResponse.sendRedirect("/app/feedback-chat/" + feedbackId);
        return null;
    }

    /** Закрыть обращение с причиной (отказ) — автору уходит сообщение. */
    @PostMapping("/feedback-chat/{id}/close")
    public String closeFeedback(
            @PathVariable("id") Long feedbackId,
            @RequestParam("reason") String reason,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        if (!adminAuthGuard.allow(request, httpServletResponse, true)) {
            return null;
        }
        String adminId = currentUserService.idAsString(request);
        if (adminId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        try {
            feedbackService.closeFeedback(feedbackId, reason, adminId);
        } catch (IllegalArgumentException e) {
            httpServletResponse.sendError(HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
            return null;
        }
        httpServletResponse.sendRedirect("/app/feedback-chat/" + feedbackId);
        return null;
    }

    /** Переоткрыть обращение может её автор. */
    @PostMapping("/feedback-chat/{id}/reopen")
    public String reopenFeedback(
            @PathVariable("id") Long feedbackId,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        String userId = currentUserService.idAsString(request);
        if (userId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        try {
            feedbackService.reopenFeedback(feedbackId, userId);
        } catch (IllegalArgumentException e) {
            httpServletResponse.sendError(HttpServletResponse.SC_NOT_FOUND, e.getMessage());
            return null;
        } catch (IllegalStateException e) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN, e.getMessage());
            return null;
        }
        httpServletResponse.sendRedirect("/app/feedback-chat/" + feedbackId);
        return null;
    }

    /** Блокировка пользователя, на которого пожаловались (супер-админ или админ канала поездок). */
    @PostMapping("/feedback-chat/{id}/ban")
    public String banForFeedback(
            @PathVariable("id") Long feedbackId,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        if (!adminAuthGuard.allow(request, httpServletResponse, true)) {
            return null;
        }
        String adminId = currentUserService.idAsString(request);
        if (adminId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        try {
            feedbackService.banForFeedback(feedbackId, adminId);
        } catch (IllegalArgumentException | IllegalStateException e) {
            httpServletResponse.sendError(HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
            return null;
        }
        httpServletResponse.sendRedirect("/app/feedback-chat/" + feedbackId);
        return null;
    }

    /** Список обращений (супер-админ и админы канала поездок). */
    @GetMapping("/feedback-list")
    public String feedbackList(HttpServletRequest request, HttpServletResponse httpServletResponse, Model model) throws IOException {
        if (!adminAuthGuard.allow(request, httpServletResponse, true)) {
            return null;
        }
        model.addAttribute("feedbacks", feedbackService.findAllFeedbacks());
        return "feedback-list";
    }

    /** Список заблокированных с ссылками на обращения. */
    @GetMapping("/bans")
    public String bans(HttpServletRequest request, HttpServletResponse httpServletResponse, Model model) throws IOException {
        if (!adminAuthGuard.allow(request, httpServletResponse, true)) {
            return null;
        }
        model.addAttribute("bans", feedbackService.findAllBans());
        return "bans";
    }

    /** Снятие бана администратором группы попутчиков или супер-админом. */
    @PostMapping("/bans/{id}/unban")
    public String unban(
            @PathVariable("id") Long banId,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse,
            RedirectAttributes redirectAttributes
    ) throws IOException {
        if (!adminAuthGuard.allow(request, httpServletResponse, true)) {
            return null;
        }
        try {
            feedbackService.unban(banId);
            redirectAttributes.addFlashAttribute("unbanSuccess", "Бан снят.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("unbanError", e.getMessage());
        }
        return "redirect:/app/bans";
    }

    @PostMapping("/feedback-chat")
    public String feedbackChatReply(
            @RequestParam("id") Long feedbackId,
            @RequestParam("text") String text,
            @RequestPart(value = "files", required = false) List<MultipartFile> files,
            HttpServletRequest request,
            HttpServletResponse httpServletResponse
    ) throws IOException {
        String userId = currentUserService.idAsString(request);
        if (userId == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Откройте приложение через Telegram");
            return null;
        }
        FeedBack feedback = feedbackService.findFeedbackOrNull(feedbackId);
        if (feedback == null) {
            httpServletResponse.sendError(HttpServletResponse.SC_NOT_FOUND, "Обращение не найдено");
            return null;
        }
        boolean admin = adminAuthGuard.isTripAdmin(request);
        boolean owner = userId.equals(feedback.getUserId());
        if (!admin && !owner) {
            httpServletResponse.sendError(HttpServletResponse.SC_FORBIDDEN, "Нет доступа к обращению");
            return null;
        }
        feedbackService.addChatByFeedbackId(feedbackId, userId, text, files);
        httpServletResponse.sendRedirect("/app/feedback-chat/" + feedbackId);
        return null;
    }
}
