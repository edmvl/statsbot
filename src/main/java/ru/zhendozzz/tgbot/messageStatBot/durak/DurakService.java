package ru.zhendozzz.tgbot.messageStatBot.durak;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Дурак онлайн: комнаты и правила живут в памяти, как в настольной игре,
 * а состояние столов сохраняется в PostgreSQL и восстанавливается при старте.
 *
 * <p>Сервер авторитетен: клиент присылает только намерение (атаковать/отбиться/
 * взять/бито), все карты, ходы и победитель считаются здесь.</p>
 */
@Slf4j
@Service
public class DurakService implements InitializingBean {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 5;
    private static final int HAND_SIZE = 6;
    private static final int MAX_TABLE = 6;
    private static final int MAX_LOG = 30;
    private static final String ID_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final Map<String, DurakRoom> rooms = new ConcurrentHashMap<>();
    private final Random random = new Random();

    @Autowired(required = false)
    private DurakRoomStore store;

    @Override
    public void afterPropertiesSet() {
        restoreRooms();
    }

    private void restoreRooms() {
        if (Objects.isNull(store)) {
            return;
        }
        try {
            List<DurakRoom> restored = store.loadAll();
            for (DurakRoom room : restored) {
                synchronized (room) {
                    if (room.status == DurakRoom.Status.FINISHED
                            || (room.status == DurakRoom.Status.WAITING && room.players.isEmpty())) {
                        deletePersisted(room.id);
                        continue;
                    }
                    // WebSocket-соединения после рестарта потеряны: до переподключения
                    // игроки считаются офлайн, иначе стол может «зависнуть» в ожидании.
                    for (DurakPlayer player : room.players) {
                        player.connected = false;
                    }
                    rooms.put(room.id, room);
                }
            }
            log.info("durak: восстановлено столов: {}", rooms.size());
        } catch (Exception e) {
            log.warn("durak: не удалось восстановить столы: {}", e.getMessage());
        }
    }

    private void persist(DurakRoom room) {
        if (Objects.isNull(store)) {
            return;
        }
        try {
            if (room.status == DurakRoom.Status.FINISHED) {
                store.delete(room.id);
            } else {
                store.save(room);
            }
        } catch (Exception e) {
            log.warn("durak: не удалось сохранить стол {}: {}", room.id, e.getMessage());
        }
    }

    private void deletePersisted(String roomId) {
        if (Objects.isNull(store)) {
            return;
        }
        try {
            store.delete(roomId);
        } catch (Exception e) {
            log.warn("durak: не удалось удалить стол {}: {}", roomId, e.getMessage());
        }
    }

    // ------------------------------------------------------------------ комнаты

    public DurakRoom create(String userId, String userName, String roomName, Integer maxPlayers) {
        cleanup();
        int max = Objects.isNull(maxPlayers) ? 4 : maxPlayers;
        max = Math.max(MIN_PLAYERS, Math.min(MAX_PLAYERS, max));
        String id;
        do {
            id = randomId();
        } while (rooms.containsKey(id));
        DurakRoom room = new DurakRoom(id, normalizeRoomName(roomName, userName), userId, max);
        room.players.add(new DurakPlayer(userId, normalizeName(userName)));
        addLog(room, "Комната создана: " + room.players.get(0).name);
        rooms.put(id, room);
        persist(room);
        return room;
    }

    public DurakRoom join(String roomId, String userId, String userName) {
        DurakRoom room = requireRoom(roomId);
        synchronized (room) {
            if (room.status == DurakRoom.Status.FINISHED) {
                throw new IllegalArgumentException("Игра уже закончилась");
            }
            DurakPlayer existing = room.player(userId);
            if (Objects.nonNull(existing)) {
                existing.connected = true;
                persist(room);
                return room;
            }
            if (room.status != DurakRoom.Status.WAITING) {
                throw new IllegalArgumentException("Игра уже началась");
            }
            if (room.players.size() >= room.maxPlayers) {
                throw new IllegalArgumentException("В комнате нет свободных мест");
            }
            DurakPlayer player = new DurakPlayer(userId, normalizeName(userName));
            room.players.add(player);
            addLog(room, player.name + " присоединился");
            persist(room);
            return room;
        }
    }

    public void start(String roomId, String userId) {
        DurakRoom room = requireRoom(roomId);
        synchronized (room) {
            if (room.status != DurakRoom.Status.WAITING) {
                throw new IllegalArgumentException("Игра уже началась");
            }
            if (!room.creatorId.equals(userId)) {
                throw new IllegalArgumentException("Начать игру может только создатель комнаты");
            }
            if (room.players.size() < MIN_PLAYERS) {
                throw new IllegalArgumentException("Нужно хотя бы два игрока");
            }
            deal(room);
            persist(room);
        }
    }

    /** Игрок закрыл стол или вышел из Mini App: место в игре сохраняем для возврата. */
    public void disconnect(String roomId, String userId) {
        DurakRoom room = rooms.get(roomId);
        if (Objects.isNull(room)) {
            return;
        }
        synchronized (room) {
            DurakPlayer player = room.player(userId);
            if (Objects.isNull(player)) {
                return;
            }
            if (room.status == DurakRoom.Status.WAITING) {
                leave(roomId, userId);
                return;
            }
            if (player.connected) {
                player.connected = false;
                addLog(room, player.name + " отключился");
                if (isAttacker(room, player) && !room.table.isEmpty()) {
                    // Ходящий пропал: не держим остальных запертыми до его возвращения.
                    room.othersMayAttack = true;
                }
                if (allDefended(room) && allAttackersPassed(room)) {
                    endBout(room, false);
                }
            }
            persist(room);
        }
    }

    public void leave(String roomId, String userId) {
        DurakRoom room = rooms.get(roomId);
        if (Objects.isNull(room)) {
            return;
        }
        synchronized (room) {
            DurakPlayer player = room.player(userId);
            if (Objects.isNull(player)) {
                return;
            }
            if (room.status == DurakRoom.Status.WAITING) {
                room.players.remove(player);
                addLog(room, player.name + " покинул комнату");
                if (room.players.isEmpty()) {
                    rooms.remove(roomId);
                    deletePersisted(roomId);
                    return;
                }
                if (room.creatorId.equals(userId)) {
                    room.creatorId = room.players.get(0).id;
                    addLog(room, "Новый создатель: " + room.players.get(0).name);
                }
                persist(room);
                return;
            }
            if (room.status == DurakRoom.Status.FINISHED) {
                player.connected = false;
                persist(room);
                return;
            }
            int index = room.players.indexOf(player);
            boolean wasActive = room.attackerIndex == index || room.defenderIndex == index;
            player.connected = false;
            player.forfeited = true;
            player.out = true;
            player.hand.clear();
            room.passedAttackers.clear();
            room.othersMayAttack = false;
            addLog(room, player.name + " вышел из игры");
            if (wasActive || !room.table.isEmpty()) {
                for (DurakRoom.TablePair pair : room.table) {
                    room.discard.add(pair.attack);
                    if (Objects.nonNull(pair.defense)) {
                        room.discard.add(pair.defense);
                    }
                }
                room.table.clear();
            }
            List<DurakPlayer> alive = room.players.stream()
                    .filter(item -> !item.out && !item.hand.isEmpty())
                    .collect(Collectors.toList());
            if (alive.size() <= 1) {
                finish(room, alive.isEmpty() ? null : alive.get(0));
                persist(room);
                return;
            }
            if (wasActive) {
                int nextAttacker = nextActive(room, room.defenderIndex);
                if (nextAttacker < 0) {
                    nextAttacker = nextActive(room, index);
                }
                room.attackerIndex = nextAttacker;
                room.defenderIndex = nextActive(room, nextAttacker);
                addLog(room, "Ход: " + room.attacker().name);
            }
            persist(room);
        }
    }

    // ------------------------------------------------------------------- ходы

    public void attack(String roomId, String userId, String cardId) {
        DurakRoom room = requireRoom(roomId);
        synchronized (room) {
            requirePlaying(room);
            DurakPlayer player = requirePlayer(room, userId);
            DurakPlayer mainAttacker = room.attacker();
            if (!isAttacker(room, player) && !room.othersMayAttack) {
                throw new IllegalArgumentException("Сначала ходит " + mainAttacker.name);
            }
            if (room.passedAttackers.contains(player.id)) {
                throw new IllegalArgumentException("Вы уже сказали «бито»");
            }
            DurakCard card = handCard(player, cardId);
            if (!legalAttack(room, player).contains(card)) {
                throw new IllegalArgumentException("Этой картой сейчас ходить нельзя");
            }
            player.hand.remove(card);
            room.table.add(new DurakRoom.TablePair(card));
            // Игрок, который только что сходил, уже не «бито». Когда подкидывает
            // любой другой, ходящий снова получает право подкинуть.
            room.passedAttackers.remove(player.id);
            if (!isAttacker(room, player) && Objects.nonNull(mainAttacker)) {
                room.passedAttackers.remove(mainAttacker.id);
            }
            addLog(room, player.name + " ходит " + card.id());
            persist(room);
        }
    }

    public void defend(String roomId, String userId, int attackIndex, String cardId) {
        DurakRoom room = requireRoom(roomId);
        synchronized (room) {
            requirePlaying(room);
            DurakPlayer player = requirePlayer(room, userId);
            if (!isDefender(room, player)) {
                throw new IllegalArgumentException("Отбиваться может только защищающийся");
            }
            if (attackIndex < 0 || attackIndex >= room.table.size()) {
                throw new IllegalArgumentException("Такой карты на столе нет");
            }
            DurakRoom.TablePair pair = room.table.get(attackIndex);
            if (Objects.nonNull(pair.defense)) {
                throw new IllegalArgumentException("Эта карта уже отбита");
            }
            DurakCard card = handCard(player, cardId);
            if (!legalDefend(room, player, attackIndex).contains(card)) {
                throw new IllegalArgumentException("Эта карта не бьёт");
            }
            player.hand.remove(card);
            pair.defense = card;
            addLog(room, player.name + " отбился " + card.id());
            if (allDefended(room) && allAttackersPassed(room)) {
                // Подкидывать больше некому — кон можно закрывать, не дожидаясь «бито».
                endBout(room, false);
            }
            persist(room);
        }
    }

    public void take(String roomId, String userId) {
        DurakRoom room = requireRoom(roomId);
        synchronized (room) {
            requirePlaying(room);
            DurakPlayer player = requirePlayer(room, userId);
            if (!isDefender(room, player)) {
                throw new IllegalArgumentException("Взять карты может только защищающийся");
            }
            if (room.table.isEmpty()) {
                throw new IllegalArgumentException("На столе нет карт");
            }
            addLog(room, player.name + " забирает карты");
            endBout(room, true);
            persist(room);
        }
    }

    public void pass(String roomId, String userId) {
        DurakRoom room = requireRoom(roomId);
        synchronized (room) {
            requirePlaying(room);
            DurakPlayer player = requirePlayer(room, userId);
            if (isDefender(room, player)) {
                throw new IllegalArgumentException("Защищающийся не говорит «бито»");
            }
            if (room.table.isEmpty()) {
                throw new IllegalArgumentException("Сначала нужно сходить");
            }
            if (room.table.stream().anyMatch(pair -> Objects.isNull(pair.defense))) {
                throw new IllegalArgumentException("Есть неотбитые карты");
            }
            if (!isAttacker(room, player) && !room.othersMayAttack) {
                throw new IllegalArgumentException("Сначала ходит " + room.attacker().name);
            }
            if (room.passedAttackers.contains(player.id)) {
                throw new IllegalArgumentException("Вы уже сказали «бито»");
            }
            if (legalAttack(room, player).isEmpty() && !isAttacker(room, player)) {
                throw new IllegalArgumentException("Вам нечем подкидывать");
            }
            room.passedAttackers.add(player.id);
            if (isAttacker(room, player)) {
                // Ходящий сказал «бито» — теперь подкидывать могут все остальные.
                room.othersMayAttack = true;
            }
            addLog(room, player.name + ": бито");
            if (allAttackersPassed(room)) {
                endBout(room, false);
            } else {
                addLog(room, "Ждём «бито» от остальных");
            }
            persist(room);
        }
    }

    // --------------------------------------------------------------- состояние

    public DurakRoom find(String roomId) {
        return Objects.isNull(roomId) ? null : rooms.get(roomId);
    }

    public DurakRoom findByUser(String userId) {
        return rooms.values().stream()
                .filter(room -> room.status != DurakRoom.Status.FINISHED)
                .filter(room -> Objects.nonNull(room.player(userId)))
                .findFirst()
                .orElse(null);
    }

    public List<DurakRoom> waitingRooms() {
        cleanup();
        return rooms.values().stream()
                .filter(room -> room.status == DurakRoom.Status.WAITING)
                .sorted((a, b) -> Long.compare(a.createdAt, b.createdAt))
                .collect(Collectors.toList());
    }

    public Map<String, Object> lobby() {
        List<Map<String, Object>> list = waitingRooms().stream().map(room -> {
            Map<String, Object> item = new LinkedHashMap<>();
            int online;
            List<String> names;
            synchronized (room) {
                online = (int) room.players.stream().filter(player -> player.connected).count();
                names = room.players.stream().map(player -> player.name).collect(Collectors.toList());
                item.put("id", room.id);
                item.put("name", room.name);
                item.put("creatorName", creatorName(room));
                item.put("players", room.players.size());
                item.put("maxPlayers", room.maxPlayers);
            }
            item.put("online", online);
            item.put("playerNames", names);
            return item;
        }).collect(Collectors.toList());

        List<Map<String, Object>> playing = rooms.values().stream()
                .filter(room -> room.status == DurakRoom.Status.PLAYING)
                .sorted((a, b) -> Long.compare(a.createdAt, b.createdAt))
                .map(room -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    synchronized (room) {
                        item.put("id", room.id);
                        item.put("name", room.name);
                        item.put("creatorName", creatorName(room));
                        item.put("maxPlayers", room.maxPlayers);
                        List<Map<String, Object>> players = room.players.stream().map(player -> {
                            Map<String, Object> view = new LinkedHashMap<>();
                            view.put("id", player.id);
                            view.put("name", player.name);
                            view.put("connected", player.connected);
                            view.put("out", player.out);
                            return view;
                        }).collect(Collectors.toList());
                        item.put("players", players);
                        item.put("online", players.stream()
                                .filter(player -> Boolean.TRUE.equals(player.get("connected")))
                                .count());
                    }
                    return item;
                }).collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("t", "lobby");
        result.put("rooms", list);
        result.put("playing", playing);
        return result;
    }

    /** Состояние стола глазами одного игрока: чужие руки не раскрываются. */
    public Map<String, Object> state(DurakRoom room, String viewerId) {
        synchronized (room) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("t", "state");
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("id", room.id);
            info.put("name", room.name);
            info.put("creatorId", room.creatorId);
            info.put("status", room.status.name());
            info.put("maxPlayers", room.maxPlayers);
            result.put("room", info);

            List<Map<String, Object>> players = new ArrayList<>();
            for (DurakPlayer player : room.players) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", player.id);
                item.put("name", player.name);
                item.put("count", player.hand.size());
                item.put("connected", player.connected);
                item.put("out", player.out);
                item.put("attacker", isAttacker(room, player));
                item.put("defender", isDefender(room, player));
                players.add(item);
            }
            result.put("players", players);

            DurakPlayer viewer = room.player(viewerId);
            Map<String, Object> you = new LinkedHashMap<>();
            you.put("id", viewerId);
            you.put("name", Objects.isNull(viewer) ? "" : viewer.name);
            you.put("hand", Objects.isNull(viewer)
                    ? List.of()
                    : viewer.hand.stream().map(DurakCard::id).collect(Collectors.toList()));
            result.put("you", you);

            result.put("table", room.table.stream().map(pair -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("attack", pair.attack.id());
                item.put("defense", Objects.isNull(pair.defense) ? null : pair.defense.id());
                return item;
            }).collect(Collectors.toList()));
            result.put("deckCount", room.deck.size());
            result.put("discardCount", room.discard.size());
            result.put("trumpCard", Objects.isNull(room.trumpCard) ? null : room.trumpCard.id());
            result.put("trumpSuit", room.trumpSuit);
            result.put("attackerId", Objects.isNull(room.attacker()) ? null : room.attacker().id);
            result.put("defenderId", Objects.isNull(room.defender()) ? null : room.defender().id);
            result.put("loserId", room.loserId);
            result.put("passed", new ArrayList<>(room.passedAttackers));
            result.put("othersMayAttack", room.othersMayAttack);
            result.put("waitingForPass", requiredPassers(room).stream()
                    .filter(player -> !room.passedAttackers.contains(player.id))
                    .map(player -> player.name)
                    .collect(Collectors.toList()));
            result.put("log", room.log.stream().skip(Math.max(0, room.log.size() - 10)).collect(Collectors.toList()));
            result.put("actions", actions(room, viewer));
            return result;
        }
    }

    private Map<String, Object> actions(DurakRoom room, DurakPlayer viewer) {
        Map<String, Object> actions = new LinkedHashMap<>();
        List<String> attack = List.of();
        Map<String, List<String>> defend = new LinkedHashMap<>();
        boolean pass = false;
        boolean take = false;
        if (Objects.nonNull(viewer) && room.status == DurakRoom.Status.PLAYING && !viewer.out) {
            List<DurakCard> attackCards = legalAttack(room, viewer);
            attack = attackCards.stream().map(DurakCard::id).collect(Collectors.toList());
            if (isDefender(room, viewer)) {
                for (int i = 0; i < room.table.size(); i++) {
                    DurakRoom.TablePair pair = room.table.get(i);
                    if (Objects.isNull(pair.defense)) {
                        List<String> cards = legalDefend(room, viewer, i).stream()
                                .map(DurakCard::id).collect(Collectors.toList());
                        defend.put(String.valueOf(i), cards);
                    }
                }
                take = !room.table.isEmpty();
            }
            pass = canPass(room, viewer);
        }
        actions.put("attack", attack);
        actions.put("defend", defend);
        actions.put("pass", pass);
        actions.put("take", take);
        return actions;
    }

    private boolean allDefended(DurakRoom room) {
        return !room.table.isEmpty()
                && room.table.stream().allMatch(pair -> Objects.nonNull(pair.defense));
    }

    /**
     * Подкидывать можно, только если у защищающегося хватит карт закрыть все
     * незакрытые атаки: одна карта защищающегося — максимум одна незакрытая пара.
     */
    private boolean canThrowIn(DurakRoom room) {
        DurakPlayer defender = room.defender();
        if (Objects.isNull(defender)) {
            return false;
        }
        long uncovered = room.table.stream()
                .filter(pair -> Objects.isNull(pair.defense))
                .count();
        return uncovered < defender.hand.size();
    }

    /** Кто ещё должен сказать «бито»: атакующие, которым есть чем подкинуть. */
    private List<DurakPlayer> requiredPassers(DurakRoom room) {
        if (!allDefended(room)) {
            return List.of();
        }
        return room.players.stream()
                .filter(player -> !isDefender(room, player))
                .filter(player -> !player.out && player.connected)
                .filter(player -> {
                    if (isAttacker(room, player)) {
                        // Ходящий всегда закрывает свой ход сам; после его «бито»
                        // он снова в списке, только если ему есть чем подкинуть.
                        return !room.othersMayAttack || !legalAttack(room, player).isEmpty();
                    }
                    return room.othersMayAttack && !legalAttack(room, player).isEmpty();
                })
                .collect(Collectors.toList());
    }

    private boolean allAttackersPassed(DurakRoom room) {
        // requiredPassers уже не содержит тех, кто сказал «бито»: пусто — кон закрыт.
        return requiredPassers(room).isEmpty();
    }

    private boolean canPass(DurakRoom room, DurakPlayer viewer) {
        if (Objects.isNull(viewer) || viewer.out || !viewer.connected || isDefender(room, viewer)) {
            return false;
        }
        if (!allDefended(room) || room.passedAttackers.contains(viewer.id)) {
            return false;
        }
        return isAttacker(room, viewer)
                || (room.othersMayAttack && !legalAttack(room, viewer).isEmpty());
    }

    // ------------------------------------------------------------------ правила

    List<DurakCard> legalAttack(DurakRoom room, DurakPlayer player) {
        if (room.status != DurakRoom.Status.PLAYING || player.out || isDefender(room, player)) {
            return List.of();
        }
        if (room.passedAttackers.contains(player.id)) {
            // Сказал «бито» — до следующей чужой карты в этом коне уже не ходит.
            return List.of();
        }
        if (room.table.isEmpty()) {
            return isAttacker(room, player) ? new ArrayList<>(player.hand) : List.of();
        }
        if (!isAttacker(room, player) && !room.othersMayAttack) {
            // Пока ходящий не сказал «бито», остальные ждут своей очереди.
            return List.of();
        }
        if (room.table.size() >= MAX_TABLE) {
            return List.of();
        }
        if (!canThrowIn(room)) {
            // У защищающегося не хватит карт закрыть ещё одну атаку.
            return List.of();
        }
        List<Integer> ranks = new ArrayList<>();
        for (DurakRoom.TablePair pair : room.table) {
            ranks.add(pair.attack.rank());
            if (Objects.nonNull(pair.defense)) {
                ranks.add(pair.defense.rank());
            }
        }
        return player.hand.stream().filter(card -> ranks.contains(card.rank())).collect(Collectors.toList());
    }

    List<DurakCard> legalDefend(DurakRoom room, DurakPlayer player, int attackIndex) {
        if (room.status != DurakRoom.Status.PLAYING || !isDefender(room, player)
                || attackIndex < 0 || attackIndex >= room.table.size()) {
            return List.of();
        }
        DurakRoom.TablePair pair = room.table.get(attackIndex);
        if (Objects.nonNull(pair.defense)) {
            return List.of();
        }
        return player.hand.stream()
                .filter(card -> card.beats(pair.attack, room.trumpSuit))
                .collect(Collectors.toList());
    }

    private void deal(DurakRoom room) {
        room.table.clear();
        room.discard.clear();
        room.deck.clear();
        room.deck.addAll(newDeck());
        room.trumpCard = room.deck.get(room.deck.size() - 1);
        room.trumpSuit = room.trumpCard.suit();
        room.loserId = null;
        room.finishedAt = 0;
        room.scored = false;
        room.passedAttackers.clear();
        room.othersMayAttack = false;
        for (DurakPlayer player : room.players) {
            player.hand.clear();
            player.out = false;
            player.forfeited = false;
            player.connected = true;
        }
        for (int i = 0; i < HAND_SIZE; i++) {
            for (DurakPlayer player : room.players) {
                player.hand.add(room.deck.remove(0));
            }
        }
        room.status = DurakRoom.Status.PLAYING;
        room.attackerIndex = lowestTrump(room);
        room.defenderIndex = nextActive(room, room.attackerIndex);
        addLog(room, "Игра началась. Козырь: " + room.trumpCard.id()
                + ". Первый ход: " + room.attacker().name);
    }

    private void endBout(DurakRoom room, boolean taken) {
        room.passedAttackers.clear();
        room.othersMayAttack = false;
        DurakPlayer attacker = room.attacker();
        DurakPlayer defender = room.defender();
        if (taken) {
            for (DurakRoom.TablePair pair : room.table) {
                defender.hand.add(pair.attack);
                if (Objects.nonNull(pair.defense)) {
                    defender.hand.add(pair.defense);
                }
            }
        } else {
            for (DurakRoom.TablePair pair : room.table) {
                room.discard.add(pair.attack);
                if (Objects.nonNull(pair.defense)) {
                    room.discard.add(pair.defense);
                }
            }
        }
        room.table.clear();

        drawAll(room, room.attackerIndex, room.defenderIndex);
        for (DurakPlayer player : room.players) {
            if (player.hand.size() > HAND_SIZE && !(taken && player == defender)) {
                // Диагностика на случай жалоб «раздало больше шести»: из колоды
                // добор всегда до шести, больше бывает только после «Взять».
                log.warn("durak: у игрока {} больше {} карт без взятки (комната {})",
                        player.name, HAND_SIZE, room.id);
            }
        }
        markOut(room);

        List<DurakPlayer> alive = room.players.stream()
                .filter(player -> !player.out && !player.hand.isEmpty())
                .collect(Collectors.toList());
        if (alive.size() <= 1) {
            finish(room, alive.isEmpty() ? null : alive.get(0));
            return;
        }
        int nextAttacker = taken ? nextActive(room, room.defenderIndex) : room.defenderIndex;
        if (nextAttacker < 0 || room.players.get(nextAttacker).out) {
            nextAttacker = nextActive(room, room.defenderIndex);
        }
        if (nextAttacker < 0) {
            nextAttacker = nextActive(room, room.attackerIndex);
        }
        room.attackerIndex = nextAttacker;
        room.defenderIndex = nextActive(room, nextAttacker);
        addLog(room, "Ход: " + room.attacker().name
                + (taken ? " (после взятки)" : ""));
        trimLog(room);
    }

    /**
     * Добор до шести: первым берёт атакующий, затем остальные по часовой стрелке,
     * защищающийся — последним.
     */
    private void drawAll(DurakRoom room, int firstIndex, int lastIndex) {
        if (room.deck.isEmpty() || firstIndex < 0 || lastIndex < 0) {
            return;
        }
        int count = room.players.size();
        List<Integer> order = new ArrayList<>();
        for (int step = 0; step < count; step++) {
            int index = (firstIndex + step) % count;
            if (index != lastIndex) {
                order.add(index);
            }
        }
        order.add(lastIndex);
        for (Integer index : order) {
            DurakPlayer player = room.players.get(index);
            if (player.out) {
                continue;
            }
            while (!room.deck.isEmpty() && player.hand.size() < HAND_SIZE) {
                player.hand.add(room.deck.remove(0));
            }
        }
    }

    private void markOut(DurakRoom room) {
        for (DurakPlayer player : room.players) {
            if (!player.out && player.hand.isEmpty()) {
                player.out = true;
                addLog(room, player.name + " вышел");
            }
        }
    }

    private void finish(DurakRoom room, DurakPlayer loser) {
        room.status = DurakRoom.Status.FINISHED;
        room.finishedAt = System.currentTimeMillis();
        room.loserId = Objects.isNull(loser) ? null : loser.id;
        addLog(room, Objects.isNull(loser) ? "Ничья" : loser.name + " — дурак");
        trimLog(room);
    }

    // --------------------------------------------------------------- вспомогательное

    private int lowestTrump(DurakRoom room) {
        int best = -1;
        int bestRank = Integer.MAX_VALUE;
        for (int i = 0; i < room.players.size(); i++) {
            for (DurakCard card : room.players.get(i).hand) {
                if (card.suit().equals(room.trumpSuit) && card.rank() < bestRank) {
                    bestRank = card.rank();
                    best = i;
                }
            }
        }
        return best >= 0 ? best : random.nextInt(room.players.size());
    }

    private int nextActive(DurakRoom room, int from) {
        int count = room.players.size();
        for (int step = 1; step <= count; step++) {
            int index = (from + step) % count;
            if (!room.players.get(index).out) {
                return index;
            }
        }
        return -1;
    }

    private boolean isAttacker(DurakRoom room, DurakPlayer player) {
        return Objects.nonNull(player) && room.attackerIndex >= 0
                && room.attackerIndex < room.players.size()
                && room.players.get(room.attackerIndex) == player;
    }

    private boolean isDefender(DurakRoom room, DurakPlayer player) {
        return Objects.nonNull(player) && room.defenderIndex >= 0
                && room.defenderIndex < room.players.size()
                && room.players.get(room.defenderIndex) == player;
    }

    private DurakPlayer requirePlayer(DurakRoom room, String userId) {
        DurakPlayer player = room.player(userId);
        if (Objects.isNull(player)) {
            throw new IllegalArgumentException("Вы не за этим столом");
        }
        return player;
    }

    private void requirePlaying(DurakRoom room) {
        if (room.status != DurakRoom.Status.PLAYING) {
            throw new IllegalArgumentException("Сейчас не идёт игра");
        }
    }

    private DurakCard handCard(DurakPlayer player, String cardId) {
        return player.hand.stream()
                .filter(card -> card.id().equals(cardId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Такой карты нет в руке"));
    }

    private DurakRoom requireRoom(String roomId) {
        DurakRoom room = find(roomId);
        if (Objects.isNull(room)) {
            throw new IllegalArgumentException("Комната не найдена");
        }
        return room;
    }

    private String creatorName(DurakRoom room) {
        DurakPlayer creator = room.player(room.creatorId);
        return Objects.isNull(creator) ? "—" : creator.name;
    }

    private List<DurakCard> newDeck() {
        List<DurakCard> deck = new ArrayList<>(36);
        for (String suit : DurakCard.SUITS) {
            for (int rank = DurakCard.MIN_RANK; rank <= DurakCard.MAX_RANK; rank++) {
                deck.add(new DurakCard(suit, rank));
            }
        }
        Collections.shuffle(deck, random);
        return deck;
    }

    private String randomId() {
        StringBuilder builder = new StringBuilder(5);
        for (int i = 0; i < 5; i++) {
            builder.append(ID_ALPHABET.charAt(random.nextInt(ID_ALPHABET.length())));
        }
        return builder.toString();
    }

    private String normalizeRoomName(String roomName, String userName) {
        String name = Objects.toString(roomName, "").trim();
        if (name.isEmpty()) {
            name = "Стол " + normalizeName(userName);
        }
        return name.length() > 48 ? name.substring(0, 47) + "…" : name;
    }

    private String normalizeName(String userName) {
        String name = Objects.toString(userName, "").trim();
        if (name.isEmpty()) {
            name = "Игрок";
        }
        return name.length() > 32 ? name.substring(0, 31) + "…" : name;
    }

    private void addLog(DurakRoom room, String message) {
        room.log.add(message);
        trimLog(room);
    }

    private void trimLog(DurakRoom room) {
        while (room.log.size() > MAX_LOG) {
            room.log.remove(0);
        }
    }

    /** Убирает давно законченные и пустые комнаты, чтобы память не росла бесконечно. */
    private void cleanup() {
        long now = System.currentTimeMillis();
        List<String> removed = new ArrayList<>();
        rooms.entrySet().removeIf(entry -> {
            DurakRoom room = entry.getValue();
            boolean remove = false;
            if (room.status == DurakRoom.Status.FINISHED) {
                remove = room.finishedAt > 0 && now - room.finishedAt > 30 * 60_000L;
            } else if (room.status == DurakRoom.Status.WAITING) {
                remove = room.players.stream().noneMatch(player -> player.connected)
                        && now - room.createdAt > 10 * 60_000L;
            }
            if (remove) {
                removed.add(entry.getKey());
            }
            return remove;
        });
        removed.forEach(this::deletePersisted);
    }
}
