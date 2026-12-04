package ru.zhendozzz.tgbot.messageStatBot.durak;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import ru.zhendozzz.tgbot.messageStatBot.dto.UserNameDto;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** WebSocket-стол дурака: лобби, комнаты и ходы. */
@Slf4j
@Component
public class DurakWebSocketHandler extends TextWebSocketHandler {

    static final String USER_ID_ATTRIBUTE = "durakUserId";

    private final DurakService service;
    private final DurakScoreService scoreService;
    private final DurakNotifyService notifyService;
    private final DurakInviteService inviteService;
    private final LogRepo logRepo;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, Client> clients = new ConcurrentHashMap<>();

    public DurakWebSocketHandler(DurakService service, DurakScoreService scoreService,
                                 DurakNotifyService notifyService, DurakInviteService inviteService,
                                 LogRepo logRepo) {
        this.service = service;
        this.scoreService = scoreService;
        this.notifyService = notifyService;
        this.inviteService = inviteService;
        this.logRepo = logRepo;
    }

    private static final class Client {
        final WebSocketSession ws;
        final String userId;
        final String name;
        String roomId;

        Client(WebSocketSession ws, String userId, String name) {
            this.ws = ws;
            this.userId = userId;
            this.name = name;
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String userId = Objects.toString(session.getAttributes().get(USER_ID_ATTRIBUTE), null);
        if (Objects.isNull(userId)) {
            closeQuietly(session);
            return;
        }
        String name = resolveName(userId);
        Client client = new Client(session, userId, name);
        clients.put(session.getId(), client);
        send(client, Map.of("t", "hello", "userId", userId, "name", name));

        try {
            DurakRoom room = service.findByUser(userId);
            if (Objects.nonNull(room)) {
                service.join(room.id, userId, name);
                client.roomId = room.id;
                pushRoom(room);
            }
        } catch (IllegalArgumentException e) {
            sendError(client, e.getMessage());
        }
        sendLobby();
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Client client = clients.remove(session.getId());
        if (Objects.isNull(client)) {
            return;
        }
        if (Objects.nonNull(client.roomId)) {
            DurakRoom room = service.find(client.roomId);
            boolean anotherConnection = clients.values().stream()
                    .anyMatch(other -> other != client && other.userId.equals(client.userId));
            if (!anotherConnection) {
                service.disconnect(client.roomId, client.userId);
                if (Objects.nonNull(room) && room.status == DurakRoom.Status.WAITING
                        && room.players.isEmpty()) {
                    inviteService.deleteInvites(room);
                }
                if (Objects.nonNull(room)) {
                    pushRoom(room);
                }
            }
        }
        sendLobby();
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Client client = clients.get(session.getId());
        if (Objects.isNull(client)) {
            return;
        }
        try {
            JsonNode node = objectMapper.readTree(message.getPayload());
            String type = node.path("t").asText("");
            switch (type) {
                case "create" -> create(client, node);
                case "join" -> join(client, node);
                case "lobby" -> sendLobby();
                case "start" -> start(client);
                case "attack" -> attack(client, node);
                case "defend" -> defend(client, node);
                case "take" -> take(client);
                case "pass" -> pass(client);
                case "leave" -> leave(client);
                case "ping" -> send(client, Map.of("t", "pong"));
                default -> sendError(client, "Неизвестная команда: " + type);
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            sendError(client, Objects.toString(e.getMessage(), "Ошибка"));
        } catch (Exception e) {
            log.warn("durak: ошибка WebSocket-команды: {}", e.getMessage());
            sendError(client, "Внутренняя ошибка");
        }
    }

    // ---------------------------------------------------------------- команды

    private void create(Client client, JsonNode node) {
        makeFree(client);
        String name = node.path("name").asText("");
        int maxPlayers = node.path("maxPlayers").asInt(4);
        DurakRoom room = service.create(client.userId, client.name, name, maxPlayers);
        client.roomId = room.id;
        pushRoom(room);
        sendLobby();
    }

    private void join(Client client, JsonNode node) {
        makeFree(client);
        String roomId = node.path("roomId").asText("");
        DurakRoom room = service.join(roomId, client.userId, client.name);
        client.roomId = room.id;
        pushRoom(room);
        sendLobby();
    }

    private void start(Client client) {
        DurakRoom room = currentRoom(client);
        service.start(room.id, client.userId);
        inviteService.deleteInvites(room);
        pushRoom(room);
        sendLobby();
    }

    private void attack(Client client, JsonNode node) {
        DurakRoom room = currentRoom(client);
        service.attack(room.id, client.userId, node.path("card").asText(""));
        pushRoom(room);
        if (room.status == DurakRoom.Status.FINISHED) {
            sendLobby();
        }
    }

    private void defend(Client client, JsonNode node) {
        DurakRoom room = currentRoom(client);
        service.defend(room.id, client.userId, node.path("index").asInt(-1), node.path("card").asText(""));
        pushRoom(room);
        if (room.status == DurakRoom.Status.FINISHED) {
            sendLobby();
        }
    }

    private void take(Client client) {
        DurakRoom room = currentRoom(client);
        service.take(room.id, client.userId);
        pushRoom(room);
        sendLobby();
    }

    private void pass(Client client) {
        DurakRoom room = currentRoom(client);
        service.pass(room.id, client.userId);
        pushRoom(room);
        sendLobby();
    }

    private void leave(Client client) {
        if (Objects.isNull(client.roomId)) {
            return;
        }
        String roomId = client.roomId;
        DurakRoom room = service.find(roomId);
        service.leave(roomId, client.userId);
        client.roomId = null;
        if (Objects.nonNull(room) && room.status == DurakRoom.Status.WAITING
                && room.players.isEmpty()) {
            inviteService.deleteInvites(room);
        }
        if (Objects.nonNull(room)) {
            pushRoom(room);
        }
        sendLobby();
    }

    private void makeFree(Client client) {
        DurakRoom existing = service.findByUser(client.userId);
        if (Objects.nonNull(existing)) {
            if (existing.status == DurakRoom.Status.PLAYING) {
                throw new IllegalArgumentException("Вы уже в игре — вернитесь к столу");
            }
            service.leave(existing.id, client.userId);
            if (existing.status == DurakRoom.Status.WAITING && existing.players.isEmpty()) {
                inviteService.deleteInvites(existing);
            }
            client.roomId = null;
        }
        if (Objects.nonNull(client.roomId)) {
            DurakRoom room = service.find(client.roomId);
            service.leave(client.roomId, client.userId);
            if (Objects.nonNull(room) && room.status == DurakRoom.Status.WAITING
                    && room.players.isEmpty()) {
                inviteService.deleteInvites(room);
            }
            client.roomId = null;
        }
    }

    private DurakRoom currentRoom(Client client) {
        if (Objects.isNull(client.roomId)) {
            throw new IllegalArgumentException("Вы не за столом");
        }
        DurakRoom room = service.find(client.roomId);
        if (Objects.isNull(room)) {
            client.roomId = null;
            throw new IllegalArgumentException("Комната не найдена");
        }
        return room;
    }

    // --------------------------------------------------------------- отправка

    private void pushRoom(DurakRoom room) {
        try {
            scoreService.awardIfFinished(room);
        } catch (Exception e) {
            log.warn("durak: не удалось начислить очки за партию {}: {}", room.id, e.getMessage());
        }
        try {
            notifyService.notifyResult(room);
        } catch (Exception e) {
            log.warn("durak: не удалось отправить итог партии {}: {}", room.id, e.getMessage());
        }
        for (Client client : clients.values()) {
            if (room.id.equals(client.roomId)) {
                send(client, service.state(room, client.userId));
            }
        }
    }

    private void sendLobby() {
        Map<String, Object> lobby = service.lobby();
        for (Client client : clients.values()) {
            send(client, lobby);
        }
    }

    private void send(Client client, Map<String, Object> payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            synchronized (client.ws) {
                if (client.ws.isOpen()) {
                    client.ws.sendMessage(new TextMessage(json));
                }
            }
        } catch (Exception e) {
            log.warn("durak: не удалось отправить сообщение: {}", e.getMessage());
        }
    }

    private void sendError(Client client, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("t", "error");
        error.put("message", message);
        send(client, error);
    }

    private String resolveName(String userId) {
        try {
            for (UserNameDto user : logRepo.findNamesByIds(Set.of(userId))) {
                if (Objects.nonNull(user.getName()) && !user.getName().isBlank()) {
                    return user.getName();
                }
            }
        } catch (Exception e) {
            log.debug("durak: не удалось найти имя игрока {}: {}", userId, e.getMessage());
        }
        return "Игрок " + userId;
    }

    private void closeQuietly(WebSocketSession session) {
        try {
            session.close(CloseStatus.NOT_ACCEPTABLE);
        } catch (Exception ignored) {
            // соединение уже закрыто
        }
    }
}
