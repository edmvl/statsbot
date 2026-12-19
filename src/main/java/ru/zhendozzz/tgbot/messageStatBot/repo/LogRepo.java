package ru.zhendozzz.tgbot.messageStatBot.repo;

import ru.zhendozzz.tgbot.messageStatBot.dto.ChatMemberViewDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatMessageDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatOptionDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChatViewDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.ChattyDaysDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.PrivateChatDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.StatsViewDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.TripViewDto;
import ru.zhendozzz.tgbot.messageStatBot.dto.UserNameDto;
import ru.zhendozzz.tgbot.messageStatBot.entity.Log;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;


@Repository
public interface LogRepo extends JpaRepository<Log, Long> {

    /** Строка лога по сообщению Telegram (для правок и пометки удаления). */
    Optional<Log> findFirstByChatIdAndMessageId(String chatId, Integer messageId);

    /**
     * Строка лога по автору и времени отправки — запасной поиск для сообщений,
     * сохранённых до появления {@code message_id}.
     */
    Optional<Log> findFirstByChatIdAndUserIdAndDateTime(String chatId, String userId, LocalDateTime dateTime);

    /**
     * Отображаемое имя пользователя (ФИО и ник) берётся из таблицы {@code users}.
     */
    @Query(value = "select concat_ws(' ', first_name, last_name) || COALESCE(' (' || user_name || ')', '') "
            + "from users where id = ?1", nativeQuery = true)
    List<String> findUserNameByUserId(String userId);

    @Query(value = "select distinct l.chat_id from log l where cast(l.chat_id as bigint)<0", nativeQuery = true)
    List<String> findDistinctChatId();

    @Query(value = "select TO_DATE(TO_CHAR(date_time, 'dd.mm.yyyy'), 'dd.mm.yyyy') as date, count(0) as sm from log l " +
            "where l.chat_id = ?1 and coalesce(l.logger_type, '') <> 'bot' " +
            "group by date order by sm desc limit 10", nativeQuery = true)
    List<ChattyDaysDto> findTopChattyDays(String chatId);

    @Query(value = "select  chat_id as chatId, user_id as userId, count(0) as count from log l " +
            "where l.chat_id = ?1 and date_time between ?2 and ?3 " +
            "and coalesce(l.logger_type, '') <> 'bot' and l.user_id is not null " +
            "group by user_id, chat_id order by count desc limit 10", nativeQuery = true)
    List<StatsViewDto> findByChatIdAndDateBetweenOrderByCountDesc(String chatId, LocalDateTime startDate, LocalDateTime endDate);

    @Query(value = "select distinct l.user_id from log l where l.chat_id = ?1 "
            + "and l.user_id is not null and coalesce(l.logger_type, '') <> 'bot'", nativeQuery = true)
    List<String> findDistinctUserIdByChatId(String chatId);

    /** То же самое, но только те, кто писал в чат начиная с указанного момента. */
    @Query(value = "select distinct l.user_id from log l " +
            "where l.chat_id = ?1 and l.date_time >= ?2 " +
            "and l.user_id is not null and coalesce(l.logger_type, '') <> 'bot'", nativeQuery = true)
    List<String> findDistinctUserIdByChatIdSince(String chatId, LocalDateTime since);

    /**
     * Участники чата (distinct user_id по логу) с именем из {@code users}.
     * Поддерживает серверный поиск по имени/нику/id и ограничение количества.
     */
    @Query(value = "select m.user_id as userId, "
            + "trim(coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, '')) as name, "
            + "u.user_name as userName, "
            + "u.avatar_path as avatarPath "
            + "from (select distinct user_id from log where chat_id = :chatId "
            + "      and user_id is not null and coalesce(logger_type, '') <> 'bot') m "
            + "left join users u on u.id = m.user_id "
            + "where (cast(:q as text) = '' "
            + "   or coalesce(u.first_name, '') ilike '%' || :q || '%' "
            + "   or coalesce(u.last_name, '') ilike '%' || :q || '%' "
            + "   or u.user_name ilike '%' || :q || '%' "
            + "   or m.user_id = :q) "
            + "order by name asc, m.user_id asc "
            + "limit :limit", nativeQuery = true)
    List<ChatMemberViewDto> findChatMembers(
            @Param("chatId") String chatId,
            @Param("q") String q,
            @Param("limit") int limit);

    /**
     * Сообщения чата с именем отправителя из {@code users}.
     */
    @Query(value = "select l.id as id, l.date_time as dateTime, l.user_id as userId, l.text as text, "
            + "l.message_id as messageId, l.reply_to_message_id as replyToMessageId, "
            + "l.edited_at as editedAt, l.deleted as deleted, "
            + "l.logger_type as loggerType, l.filetype as fileType, l.file as file, l.file_name as fileName, "
            + "u.first_name as firstName, u.last_name as lastName, u.user_name as userName, "
            + "u.avatar_path as avatarPath, "
            + "r.text as replyText, r.filetype as replyFileType, "
            + "ru.first_name as replyFirstName, ru.last_name as replyLastName, ru.user_name as replyUserName "
            + "from log l left join users u on u.id = l.user_id "
            + "left join log r on r.id = (select max(r2.id) from log r2 "
            + "    where r2.chat_id = l.chat_id and r2.message_id = l.reply_to_message_id) "
            + "left join users ru on ru.id = r.user_id "
            + "where l.chat_id = :chatId order by l.date_time desc",
            countQuery = "select count(*) from log where chat_id = :chatId",
            nativeQuery = true)
    Page<ChatMessageDto> getMessagesByChatId(@Param("chatId") String chatId, Pageable pageable);

    @Query("select count(l) from Log l where l.chatId = :chatId "
            + "and (l.dateTime > :dateTime or (l.dateTime = :dateTime and l.id > :id))")
    long countNewerMessages(@Param("chatId") String chatId,
                            @Param("dateTime") LocalDateTime dateTime,
                            @Param("id") Long id);

    @Query(value = "select chat_name from log where chat_id = ?1 and chat_name is not null order by id desc limit 1", nativeQuery = true)
    String findChatNameByChatId(String chatId);

    @Query(value = "select chat_id as chatId, chat_name as chatName, "
            + "to_char(date_time, 'DD.MM.YYYY HH24:MI') as lastMessage "
            + "from (select distinct on (chat_id) chat_id, chat_name, date_time from log where chat_name is not null "
            + "order by chat_id, id desc) as t "
            + "order by date_time desc", nativeQuery = true)
    List<ChatViewDto> getAllChats();

    /**
     * Личные чаты с ботом: id положительный (у групп и каналов он отрицательный).
     * Для каждого чата — последнее сообщение, время и общее количество сообщений.
     */
    /**
     * Сообщения чата за интервал для саммари: без пустых, служебных и удалённых,
     * в хронологическом порядке.
     */
    @Query("select l from Log l where l.chatId = :chatId "
            + "and l.dateTime >= :from and l.dateTime < :to "
            + "and l.text is not null and l.text <> '' "
            + "and (l.loggerType is null or l.loggerType <> 'bot') "
            + "and (l.deleted is null or l.deleted = false) "
            + "order by l.dateTime asc, l.id asc")
    List<Log> findForSummary(@Param("chatId") String chatId,
                             @Param("from") LocalDateTime from,
                             @Param("to") LocalDateTime to);

    /** id сообщений пользователя в чате, которые бот ещё не помечал удалёнными. */
    @Query("select distinct l.messageId from Log l where l.chatId = :chatId and l.userId = :userId "
            + "and l.messageId is not null and (l.deleted is null or l.deleted = false) "
            + "and (l.loggerType is null or l.loggerType <> 'bot') order by l.messageId asc")
    List<Integer> findMessageIdsForDeletion(@Param("chatId") String chatId,
                                             @Param("userId") String userId);

    /** Помечает успешно удалённые сообщения, чтобы не пытаться удалять их снова. */
    @Transactional
    @Modifying
    @Query("update Log l set l.deleted = true where l.chatId = :chatId "
            + "and l.userId = :userId and l.messageId in :ids")
    int markDeleted(@Param("chatId") String chatId,
                     @Param("userId") String userId,
                     @Param("ids") Collection<Integer> ids);

    /**
     * Сообщения саммари в истории бота за конкретную дату — нужны, чтобы при «переслать
     * заново» убрать старое сообщение, даже если его id ещё не сохранён в настройках.
     */
    @Query("select l from Log l where l.chatId = :chatId and l.loggerType = 'bot' "
            + "and (l.text like :sarcastic or l.text like :neutral) "
            + "and (l.deleted is null or l.deleted = false) "
            + "order by l.dateTime desc, l.id desc")
    List<Log> findSummaryMessages(@Param("chatId") String chatId,
                                  @Param("sarcastic") String sarcastic,
                                  @Param("neutral") String neutral);

    /** Отображаемые имена для набора id: «Имя Фамилия», ник или сам id. */
    @Query(value = "select id as id, "
            + "coalesce(nullif(trim(coalesce(first_name, '') || ' ' || coalesce(last_name, '')), ''), "
            + "         user_name, id) as name "
            + "from users where id in (:ids)", nativeQuery = true)
    List<UserNameDto> findNamesByIds(@Param("ids") Collection<String> ids);

    @Query(value = "select chat_id as chatId, max(chat_name) as chatName "
            + "from log where chat_id like '-%' group by chat_id order by max(date_time) desc",
            nativeQuery = true)
    List<ChatOptionDto> findGroupChats();

    /** Группы, в которых пользователь писал — для выбора получателя граффити. */
    @Query(value = "select l.chat_id as chatId, max(l.chat_name) as chatName "
            + "from log l where l.user_id = :userId and l.chat_id like '-%' "
            + "group by l.chat_id order by max(l.date_time) desc",
            nativeQuery = true)
    List<ChatOptionDto> findGroupChatsByUserId(@Param("userId") String userId);

    @Query(value = "select t.chat_id as chatId, "
            + "to_char(t.date_time, 'DD.MM.YYYY HH24:MI') as lastMessage, "
            + "t.text as lastText, "
            + "(select count(*) from log l2 where l2.chat_id = t.chat_id) as messageCount, "
            + "u.first_name as firstName, u.last_name as lastName, "
            + "u.user_name as userName, u.avatar_path as avatarPath "
            + "from (select distinct on (chat_id) chat_id, date_time, text "
            + "      from log where chat_id ~ '^[0-9]+$' "
            + "      order by chat_id, id desc) t "
            + "left join users u on u.id = t.chat_id "
            + "order by t.date_time desc", nativeQuery = true)
    List<PrivateChatDto> findPrivateChats();

    @Query(value = "select l.id as logId, l.user_id as userId, l.date_time as dateTime, u.user_name as userName, "
            + "u.first_name as firstName, u.last_name as lastName, u.avatar_path as avatarPath, "
            + "l.edited_at as editedAt, l.deleted as deleted, "
            + "l.trip_from as tripFrom, l.trip_to as tripTo, l.trip_time as tripTime, "
            + "l.trip_seats as tripSeats, l.trip_seeking_car as tripSeekingCar, "
            + "l.message_id as messageId, "
            + "replace(l.text, '\r', CHR(13)) as text, "
            + "(select round(avg(stars), 2) from rating where rating.user_id = l.user_id) as rating, "
            + "(select string_agg(comment, CHR(13)) from rating where rating.user_id = l.user_id) as comments, "
            + "(select count(*) from log l2 where l2.user_id = l.user_id and l2.chat_id = l.chat_id) as cnt "
            + "from log l left join users u on u.id = l.user_id "
            + "where l.chat_id = (select chat_id from chat_settings where setting_name = 'trip_channel' and setting_value = 'true' order by id limit 1) "
            + "and l.date_time >= :dateFrom "
            + "and l.date_time <= :dateTo "
            + "and (l.trip_from is not null or l.trip_to is not null) "
            + "and l.trip_duplicate_of is null "
            + "and (cast(:tripFrom as text) = '' or l.trip_from = :tripFrom) "
            + "and (cast(:tripTo as text) = '' or l.trip_to = :tripTo) "
            + "and (cast(:hideSeekers as boolean) = false or coalesce(l.trip_seeking_car, false) = false) "
            + "and (cast(:author as text) = '' or u.first_name ilike '%' || :author || '%' "
            + "or u.last_name ilike '%' || :author || '%' or u.user_name ilike '%' || :author || '%') "
            + "and (cast(:searchText as text) = '' or lower(l.text) like lower('%' || :searchText || '%')) "
            + "order by "
            + "case when l.trip_time is not null and l.trip_time >= :now then 0 else 1 end, "
            + "case when l.trip_time is not null and l.trip_time >= :now then l.trip_time end asc nulls last, "
            + "l.date_time desc "
            + "limit :limit offset :offset", nativeQuery = true)
    List<TripViewDto> getTripChatWithRating(
            @Param("offset") int offset,
            @Param("limit") int limit,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo,
            @Param("tripFrom") String tripFrom,
            @Param("tripTo") String tripTo,
            @Param("hideSeekers") boolean hideSeekers,
            @Param("author") String author,
            @Param("searchText") String searchText,
            @Param("now") LocalDateTime now);

    @Query(value = "select distinct trip_from from log "
            + "where trip_from is not null and trip_from <> '' order by trip_from", nativeQuery = true)
    List<String> findDistinctTripFrom();

    @Query(value = "select distinct trip_to from log "
            + "where trip_to is not null and trip_to <> '' order by trip_to", nativeQuery = true)
    List<String> findDistinctTripTo();

    List<Log> findTop500ByChatIdAndTripParsedFalseOrderByIdAsc(String chatId);

    @Query(value = "select * from log "
            + "where chat_id = :chatId and user_id = :userId "
            + "and coalesce(trip_from, '') = coalesce(cast(:tripFrom as varchar), '') "
            + "and coalesce(trip_to, '') = coalesce(cast(:tripTo as varchar), '') "
            + "and trip_time >= :start and trip_time < :end "
            + "and (trip_from is not null or trip_to is not null) "
            + "order by trip_time, id", nativeQuery = true)
    List<Log> findTripCandidatesForDay(@Param("chatId") String chatId,
                                       @Param("userId") String userId,
                                       @Param("tripFrom") String tripFrom,
                                       @Param("tripTo") String tripTo,
                                       @Param("start") LocalDateTime start,
                                       @Param("end") LocalDateTime end);

    @Query(value = "select distinct user_id from log "
            + "where chat_id = :chatId and trip_time is not null "
            + "and (trip_from is not null or trip_to is not null)", nativeQuery = true)
    List<String> findDistinctTripUserIds(@Param("chatId") String chatId);

    @Query(value = "select * from log "
            + "where chat_id = :chatId and user_id = :userId and trip_time is not null "
            + "and (trip_from is not null or trip_to is not null) "
            + "order by coalesce(trip_from, ''), coalesce(trip_to, ''), trip_time, id", nativeQuery = true)
    List<Log> findTripRowsForUser(@Param("chatId") String chatId, @Param("userId") String userId);
}
