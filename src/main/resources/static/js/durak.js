(function () {
    'use strict';

    const $ = (id) => document.getElementById(id);
    const tg = window.Telegram && window.Telegram.WebApp ? window.Telegram.WebApp : null;
    const SUIT_SYMBOL = {S: '♠', H: '♥', D: '♦', C: '♣'};
    const SUIT_NAME = {S: 'пики', H: 'червы', D: 'бубны', C: 'трефы'};

    let ws = null;
    let myId = null;
    let myName = '';
    let current = null;
    let selectedPair = null;
    let autoJoin = null;
    let reconnectTimer = null;
    let toastTimer = null;
    let reconnectAttempts = 0;
    let previousTableCards = new Set();
    let currentRoomId = null;
    let inviteRoomId = null;

    function startParam() {
        try {
            const fromQuery = new URLSearchParams(location.search).get('room');
            if (fromQuery) {
                return fromQuery;
            }
        } catch (e) {
            // ignore
        }
        try {
            const value = tg && tg.initDataUnsafe ? tg.initDataUnsafe.start_param : null;
            return value && value.indexOf('durak_') === 0 ? value.substring(6) : null;
        } catch (e) {
            return null;
        }
    }

    function connect() {
        const proto = location.protocol === 'https:' ? 'wss://' : 'ws://';
        const auth = new URLSearchParams(location.search).get('_auth');
        const query = auth ? '?_auth=' + encodeURIComponent(auth) : '';
        ws = new WebSocket(proto + location.host + '/ws/durak' + query);
        ws.onopen = function () {
            reconnectAttempts = 0;
        };
        ws.onmessage = function (event) {
            let message;
            try {
                message = JSON.parse(event.data);
            } catch (e) {
                return;
            }
            handle(message);
        };
        ws.onclose = function () {
            scheduleReconnect();
        };
        ws.onerror = function () {
            // onclose переподключит
        };
    }

    function scheduleReconnect() {
        if (reconnectTimer) {
            return;
        }
        reconnectAttempts += 1;
        const delay = Math.min(10000, 1000 * reconnectAttempts);
        toast('Связь потеряна, переподключаюсь…');
        reconnectTimer = setTimeout(function () {
            reconnectTimer = null;
            connect();
        }, delay);
    }

    function send(payload) {
        if (!ws || ws.readyState !== WebSocket.OPEN) {
            toast('Нет соединения, подождите');
            return false;
        }
        try {
            ws.send(JSON.stringify(payload));
            return true;
        } catch (e) {
            toast('Не удалось отправить ход');
            return false;
        }
    }

    function handle(message) {
        switch (message.t) {
            case 'hello':
                myId = message.userId;
                myName = message.name || '';
                break;
            case 'lobby':
                renderLobby(message.rooms || []);
                if (!current && autoJoin) {
                    const roomId = autoJoin;
                    autoJoin = null;
                    send({t: 'join', roomId: roomId});
                }
                break;
            case 'state':
                autoJoin = null;
                current = message;
                selectedPair = null;
                renderState();
                break;
            case 'error':
                toast(message.message || 'Ошибка');
                break;
            case 'pong':
                break;
            default:
                break;
        }
    }

    function renderLobby(rooms) {
        const list = $('rooms');
        list.innerHTML = '';
        if (!rooms.length) {
            const empty = document.createElement('p');
            empty.className = 'empty';
            empty.textContent = 'Пока нет открытых столов. Создайте свой.';
            list.appendChild(empty);
        } else {
            rooms.forEach(function (room) {
                const item = document.createElement('div');
                item.className = 'room-item';

                const main = document.createElement('div');
                main.className = 'room-item-main';
                const title = document.createElement('span');
                title.className = 'room-item-title';
                title.textContent = room.name;
                const desc = document.createElement('span');
                desc.className = 'room-item-desc';
                desc.textContent = 'Создатель: ' + room.creatorName + ' · ' + room.players + '/' + room.maxPlayers;
                main.appendChild(title);
                main.appendChild(desc);

                const join = document.createElement('button');
                join.type = 'button';
                join.className = 'join-btn';
                join.textContent = 'Сесть';
                join.disabled = room.players >= room.maxPlayers;
                join.addEventListener('click', function () {
                    send({t: 'join', roomId: room.id});
                });

                item.appendChild(main);
                item.appendChild(join);
                list.appendChild(item);
            });
        }
        if (!current) {
            showLobby();
        }
    }

    function renderState() {
        if (!current) {
            showLobby();
            return;
        }
        const room = current.room;
        if (currentRoomId !== room.id) {
            currentRoomId = room.id;
            previousTableCards = new Set();
        }
        $('roomName').textContent = room.name || ('Стол ' + room.id);
        $('roomCode').textContent = 'Комната ' + room.id;
        $('trumpStat').textContent = current.trumpCard ? 'Козырь: ' + cardText(current.trumpCard) : 'Козырь: —';
        $('deckStat').textContent = 'Колода: ' + current.deckCount;
        $('discardStat').textContent = 'Сброс: ' + current.discardCount;

        $('lobby').hidden = true;
        $('room').hidden = false;
        $('waiting').hidden = room.status !== 'WAITING';
        $('tableWrap').hidden = room.status !== 'PLAYING';
        $('finished').hidden = room.status !== 'FINISHED';

        if (room.status === 'WAITING') {
            renderWaiting();
        } else if (room.status === 'PLAYING') {
            renderSeats();
            renderMySeat();
            renderTable();
            renderDeck();
            renderHand();
            renderStatus();
            renderLog();
        } else {
            renderFinished();
            loadTop();
        }
    }

    function renderWaiting() {
        const wrap = $('waitingPlayers');
        wrap.innerHTML = '';
        current.players.forEach(function (player) {
            const row = document.createElement('div');
            row.className = 'waiting-player';
            const name = document.createElement('span');
            name.className = 'name';
            name.textContent = player.name + (player.id === myId ? ' (вы)' : '');
            row.appendChild(name);
            if (player.id === current.room.creatorId) {
                row.appendChild(badge('Создатель', true));
            }
            wrap.appendChild(row);
        });
        const start = $('startBtn');
        start.hidden = !(current.room.creatorId === myId && current.players.length >= 2);
        $('inviteBtn').hidden = false;
        $('leaveBtn').hidden = false;
    }

    function renderSeats() {
        const wrap = $('seats');
        wrap.innerHTML = '';
        const opponents = current.players.filter(function (player) {
            return player.id !== myId;
        });
        opponents.forEach(function (player, index) {
            const seat = document.createElement('div');
            seat.className = 'seat seat-' + seatPosition(opponents.length, index)
                + (player.attacker || player.defender ? ' active' : '');

            const head = document.createElement('div');
            head.className = 'seat-head';
            const name = document.createElement('span');
            name.className = 'seat-name';
            name.textContent = player.name;
            head.appendChild(name);
            const badges = document.createElement('span');
            badges.className = 'seat-badges';
            if (player.attacker) {
                badges.appendChild(badge('ходит', true));
            } else if (player.defender) {
                badges.appendChild(badge('отбивается', false));
            }
            seat.appendChild(head);
            seat.appendChild(badges);

            const meta = document.createElement('div');
            meta.className = 'seat-meta';
            const mini = document.createElement('span');
            mini.className = 'mini-cards';
            const count = Math.min(player.count, 6);
            for (let i = 0; i < count; i++) {
                const c = document.createElement('span');
                c.className = 'mini-card';
                mini.appendChild(c);
            }
            meta.appendChild(mini);
            const info = document.createElement('span');
            info.textContent = player.out ? 'вышел' : player.count + ' карт';
            if (!player.connected) {
                info.textContent += ' · нет связи';
            }
            meta.appendChild(info);
            seat.appendChild(meta);
            wrap.appendChild(seat);
        });
    }

    function seatPosition(count, index) {
        if (count <= 1) {
            return 'top';
        }
        if (count === 2) {
            return index === 0 ? 'top-left' : 'top-right';
        }
        if (count === 3) {
            return ['top', 'left', 'right'][index] || 'top';
        }
        return ['top-left', 'top-right', 'left', 'right'][index] || 'top';
    }

    function renderMySeat() {
        const me = (current.players || []).filter(function (player) {
            return player.id === myId;
        })[0];
        $('mySeatName').textContent = me ? me.name + ' (вы)' : 'Вы';
        const badges = $('mySeatBadges');
        badges.innerHTML = '';
        if (me && me.attacker) {
            badges.appendChild(badge('ходите', true));
        } else if (me && me.defender) {
            badges.appendChild(badge('отбиваетесь', false));
        }
    }

    function renderTable() {
        const table = $('tableCards');
        table.innerHTML = '';
        const nextCards = new Set();
        if (!current.table.length) {
            const empty = document.createElement('div');
            empty.className = 'table-empty';
            empty.textContent = current.defenderId === myId ? 'Ждём карту от атакующего' : 'Стол пуст';
            table.appendChild(empty);
            previousTableCards = nextCards;
            return;
        }
        current.table.forEach(function (pair, index) {
            const canDefend = !!(current.actions.defend && current.actions.defend[String(index)]);
            const pairEl = document.createElement('div');
            pairEl.className = 'table-pair'
                + (canDefend ? ' selectable' : '')
                + (selectedPair === index ? ' selected' : '');
            const attackEl = makeCard(pair.attack, {small: true});
            if (!previousTableCards.has(pair.attack)) {
                attackEl.classList.add('card-played');
            }
            nextCards.add(pair.attack);
            pairEl.appendChild(attackEl);
            if (pair.defense) {
                const defenseEl = makeCard(pair.defense, {small: true});
                if (!previousTableCards.has(pair.defense)) {
                    defenseEl.classList.add('card-played');
                }
                nextCards.add(pair.defense);
                pairEl.appendChild(defenseEl);
            } else {
                const slot = document.createElement('div');
                slot.className = 'defense-slot';
                pairEl.appendChild(slot);
            }
            if (canDefend) {
                pairEl.addEventListener('click', function () {
                    selectedPair = index;
                    renderTable();
                    renderHand();
                    renderStatus();
                });
            }
            table.appendChild(pairEl);
        });
        previousTableCards = nextCards;
    }

    function renderDeck() {
        const zone = $('deckZone');
        zone.innerHTML = '';
        const stack = document.createElement('div');
        stack.className = 'deck-stack';
        if (current.deckCount > 0) {
            for (let i = 0; i < Math.min(3, current.deckCount); i++) {
                const back = document.createElement('div');
                back.className = 'card back small deck-card';
                back.style.transform = 'translate(' + (i * 2) + 'px,' + (-i * 2) + 'px)';
                stack.appendChild(back);
            }
        }
        const count = document.createElement('span');
        count.className = 'deck-count';
        count.textContent = 'Колода: ' + current.deckCount;
        zone.appendChild(stack);
        zone.appendChild(count);

        if (current.trumpCard) {
            const trump = document.createElement('div');
            trump.className = 'deck-trump';
            const label = document.createElement('span');
            label.className = 'deck-label';
            label.textContent = 'Козырь';
            trump.appendChild(makeCard(current.trumpCard, {small: true}));
            trump.appendChild(label);
            zone.appendChild(trump);
        }
    }

    function renderHand() {
        const hand = $('myHand');
        hand.innerHTML = '';
        const cards = (current.you && current.you.hand) || [];
        $('handCount').textContent = cards.length ? '(' + cards.length + ')' : '';
        const middle = (cards.length - 1) / 2;
        cards.forEach(function (cardId, index) {
            const playable = isPlayable(cardId);
            const el = makeCard(cardId, {playable: playable, interactive: true});
            const offset = index - middle;
            el.style.setProperty('--tilt', Math.max(-10, Math.min(10, offset * 2.2)) + 'deg');
            el.style.setProperty('--lift', Math.abs(offset) * 1.5 + 'px');
            el.style.zIndex = String(index + 1);
            el.addEventListener('click', function () {
                playCard(cardId);
            });
            hand.appendChild(el);
        });
    }

    function isPlayable(cardId) {
        if (!current.actions) {
            return false;
        }
        if ((current.actions.attack || []).indexOf(cardId) >= 0) {
            return true;
        }
        if (current.actions.defend) {
            return Object.keys(current.actions.defend).some(function (index) {
                return (current.actions.defend[index] || []).indexOf(cardId) >= 0;
            });
        }
        return false;
    }

    function playCard(cardId) {
        if (!current) {
            return;
        }
        const actions = current.actions || {};
        if (current.defenderId === myId) {
            const pairs = Object.keys(actions.defend || {}).filter(function (index) {
                return (actions.defend[index] || []).indexOf(cardId) >= 0;
            });
            if (!pairs.length) {
                toast('Этой картой не отбить');
                return;
            }
            let index = selectedPair;
            if (index === null || pairs.indexOf(String(index)) < 0) {
                index = Number(pairs[0]);
            }
            if (send({t: 'defend', index: index, card: cardId})) {
                selectedPair = null;
            }
            return;
        }
        if ((actions.attack || []).indexOf(cardId) >= 0) {
            send({t: 'attack', card: cardId});
            return;
        }
        toast('Сейчас этой картой ходить нельзя');
    }

    function renderStatus() {
        const status = $('status');
        const passBtn = $('passBtn');
        const takeBtn = $('takeBtn');
        passBtn.hidden = !(current.actions && current.actions.pass);
        takeBtn.hidden = !(current.actions && current.actions.take);

        if (current.defenderId === myId) {
            if (!current.table.length) {
                status.textContent = 'Ждём карту от атакующего.';
            } else if (selectedPair !== null) {
                status.innerHTML = 'Выберите карту, чтобы отбить <strong>' + cardText(current.table[selectedPair].attack) + '</strong>.';
            } else {
                status.innerHTML = 'Вы отбиваетесь. Выберите карту или нажмите «Взять».';
            }
        } else if (current.attackerId === myId) {
            status.innerHTML = current.table.length
                ? 'Ваш ход: подкиньте карту или нажмите «Бито».'
                : 'Ваш ход: выберите карту для атаки.';
        } else {
            const attacker = playerName(current.attackerId);
            status.innerHTML = 'Ходит <strong>' + escapeHtml(attacker) + '</strong>. Можно подкинуть карту того же достоинства.';
        }
    }

    function renderLog() {
        const log = $('log');
        log.textContent = (current.log || []).join('\n');
        log.scrollTop = log.scrollHeight;
    }

    function renderFinished() {
        const loser = current.loserId;
        const title = $('finishTitle');
        const text = $('finishText');
        if (loser === myId) {
            title.textContent = 'Вы — дурак 😅';
            text.textContent = 'В следующий раз повезёт. Создайте новую комнату или присоединяйтесь к другой.';
        } else if (loser) {
            title.textContent = 'Дурак: ' + playerName(loser);
            text.textContent = 'Игра окончена. Можно создать новый стол.';
        } else {
            title.textContent = 'Ничья';
            text.textContent = 'Все вышли одновременно — победила дружба.';
        }
    }

    function loadTop() {
        fetch('/app/durak/top', {headers: {'Accept': 'application/json'}})
            .then(function (response) {
                return response.ok ? response.json() : [];
            })
            .then(renderTop)
            .catch(function () {
                // топ не критичен для игры
            });
    }

    function renderTop(list) {
        const wrap = $('topList');
        wrap.innerHTML = '';
        if (!list || !list.length) {
            const empty = document.createElement('p');
            empty.className = 'empty';
            empty.textContent = 'Пока никто не выигрывал — станьте первым.';
            wrap.appendChild(empty);
            return;
        }
        list.forEach(function (row) {
            const item = document.createElement('div');
            item.className = 'top-row';
            const place = document.createElement('span');
            place.className = 'top-place' + (row.place <= 3 ? ' top-place-' + row.place : '');
            place.textContent = row.place;
            const name = document.createElement('span');
            name.className = 'top-name';
            name.textContent = row.name || 'Игрок';
            const points = document.createElement('span');
            points.className = 'top-points';
            points.textContent = row.points + ' очк.';
            const wins = document.createElement('span');
            wins.className = 'top-wins';
            wins.textContent = row.wins + ' поб.';
            item.appendChild(place);
            item.appendChild(name);
            item.appendChild(points);
            item.appendChild(wins);
            wrap.appendChild(item);
        });
    }

    function showLobby() {
        $('lobby').hidden = false;
        $('room').hidden = true;
        $('waiting').hidden = true;
        $('tableWrap').hidden = true;
        $('finished').hidden = true;
    }

    function leaveRoom() {
        if (send({t: 'leave'})) {
            current = null;
            selectedPair = null;
            showLobby();
        }
    }

    function openInviteModal() {
        if (!current) {
            return;
        }
        inviteRoomId = current.room.id;
        const select = $('inviteChat');
        const available = select && select.options.length > 0;
        $('sendInviteBtn').disabled = !available;
        $('inviteModal').hidden = false;
    }

    function closeInviteModal() {
        $('inviteModal').hidden = true;
        inviteRoomId = null;
    }

    function sendInvite() {
        if (!inviteRoomId) {
            return;
        }
        const select = $('inviteChat');
        const chatId = select ? select.value : '';
        if (!chatId) {
            toast('Выберите чат');
            return;
        }
        const button = $('sendInviteBtn');
        button.disabled = true;
        fetch('/app/durak/invite', {
            method: 'POST',
            headers: {'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8'},
            body: new URLSearchParams({roomId: inviteRoomId, chatId: chatId})
        }).then(function (response) {
            return response.json().then(function (data) {
                return {ok: response.ok, data: data};
            });
        }).then(function (result) {
            if (!result.ok) {
                throw new Error(result.data.error || 'Не удалось отправить приглашение');
            }
            closeInviteModal();
            toast('Приглашение отправлено: ' + (result.data.chatName || 'в чат'));
        }).catch(function (error) {
            toast(error.message);
        }).finally(function () {
            button.disabled = false;
        });
    }

    // ------------------------------------------------------------- карты и DOM

    function cardInfo(id) {
        const suit = id.charAt(id.length - 1);
        const rank = id.substring(0, id.length - 1);
        return {id: id, suit: suit, rank: rank, red: suit === 'H' || suit === 'D'};
    }

    function cardText(id) {
        const info = cardInfo(id);
        return info.rank + (SUIT_SYMBOL[info.suit] || info.suit);
    }

    function makeCard(id, options) {
        const opts = options || {};
        const info = cardInfo(id);
        const el = document.createElement(opts.interactive ? 'button' : 'div');
        if (opts.interactive) {
            el.type = 'button';
        }
        el.className = 'card'
            + (info.red ? ' red' : '')
            + (opts.small ? ' small' : '')
            + (opts.playable ? ' playable' : '');

        const top = document.createElement('span');
        top.className = 'corner';
        top.textContent = info.rank;
        const pip = document.createElement('span');
        pip.className = 'pip';
        pip.textContent = SUIT_SYMBOL[info.suit] || info.suit;
        const bottom = document.createElement('span');
        bottom.className = 'corner bottom';
        bottom.textContent = info.rank;

        el.appendChild(top);
        el.appendChild(pip);
        el.appendChild(bottom);
        el.setAttribute('aria-label', info.rank + ' ' + (SUIT_NAME[info.suit] || info.suit));
        return el;
    }

    function badge(text, accent) {
        const el = document.createElement('span');
        el.className = 'badge' + (accent ? ' accent' : '');
        el.textContent = text;
        return el;
    }

    function playerName(id) {
        if (!current || !current.players) {
            return 'игрок';
        }
        const player = current.players.filter(function (p) {
            return p.id === id;
        })[0];
        return player ? player.name : 'игрок';
    }

    function escapeHtml(value) {
        return String(value == null ? '' : value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function toast(message) {
        const el = $('toast');
        el.textContent = message;
        el.hidden = false;
        if (toastTimer) {
            clearTimeout(toastTimer);
        }
        toastTimer = setTimeout(function () {
            el.hidden = true;
        }, 3500);
    }

    // ---------------------------------------------------------------- события

    $('createForm').addEventListener('submit', function (event) {
        event.preventDefault();
        const max = Number($('maxPlayers').value) || 4;
        send({t: 'create', name: $('createRoomName').value, maxPlayers: max});
    });

    $('refreshBtn').addEventListener('click', function () {
        send({t: 'lobby'});
    });

    $('startBtn').addEventListener('click', function () {
        send({t: 'start'});
    });

    $('inviteBtn').addEventListener('click', openInviteModal);
    $('sendInviteBtn').addEventListener('click', sendInvite);
    $('cancelInviteBtn').addEventListener('click', closeInviteModal);

    $('leaveBtn').addEventListener('click', leaveRoom);
    $('leaveGameBtn').addEventListener('click', leaveRoom);

    $('passBtn').addEventListener('click', function () {
        send({t: 'pass'});
    });

    $('takeBtn').addEventListener('click', function () {
        send({t: 'take'});
    });

    $('newGameBtn').addEventListener('click', leaveRoom);

    autoJoin = startParam();
    connect();
    loadTop();

    if (tg && typeof tg.ready === 'function') {
        tg.ready();
    }
    if (tg && typeof tg.expand === 'function') {
        tg.expand();
    }

    setInterval(function () {
        if (ws && ws.readyState === WebSocket.OPEN) {
            ws.send(JSON.stringify({t: 'ping'}));
        }
    }, 25000);

    window.addEventListener('beforeunload', function () {
        if (ws) {
            ws.close();
        }
    });
})();
