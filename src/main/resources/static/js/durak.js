(function () {
    'use strict';

    const $ = (id) => document.getElementById(id);
    const tg = window.Telegram && window.Telegram.WebApp ? window.Telegram.WebApp : null;
    const SUIT_SYMBOL = {S: '♠', H: '♥', D: '♦', C: '♣'};
    const SUIT_NAME = {S: 'пики', H: 'червы', D: 'бубны', C: 'трефы'};
    const SUIT_ORDER = {S: 0, H: 1, C: 2, D: 3};
    const RANK_VALUE = {J: 11, Q: 12, K: 13, A: 14};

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

    const DISPLAY_KEY = 'durak.display.v1';
    const DISPLAY_DEFAULTS = {trumpRight: true, sortSuits: true, sortRanks: true};
    const display = Object.assign({}, DISPLAY_DEFAULTS);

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
                renderLobby(message.rooms || [], message.playing || []);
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

    function renderLobby(rooms, playing) {
        renderBusy(playing || []);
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
                if (room.playerNames && room.playerNames.length) {
                    desc.textContent += ' · ' + room.playerNames.join(', ');
                }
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

    function renderBusy(playing) {
        const list = $('busyList');
        list.innerHTML = '';
        if (!playing.length) {
            const empty = document.createElement('p');
            empty.className = 'empty';
            empty.textContent = 'Пока никто не играет.';
            list.appendChild(empty);
            return;
        }
        playing.forEach(function (room) {
            const item = document.createElement('div');
            item.className = 'busy-item';

            const head = document.createElement('div');
            head.className = 'busy-head';
            const title = document.createElement('span');
            title.className = 'busy-title';
            title.textContent = room.name;
            const count = document.createElement('span');
            count.className = 'busy-count';
            const players = room.players || [];
            const online = players.filter(function (player) {
                return player.connected;
            }).length;
            count.textContent = players.length + '/' + room.maxPlayers + ' · онлайн ' + online;
            head.appendChild(title);
            head.appendChild(count);
            item.appendChild(head);

            const names = document.createElement('div');
            names.className = 'busy-players';
            players.forEach(function (player) {
                const row = document.createElement('span');
                row.className = 'busy-player' + (player.connected ? ' online' : '');
                const dot = document.createElement('span');
                dot.className = 'online-dot';
                const name = document.createElement('span');
                name.textContent = player.name;
                row.appendChild(dot);
                row.appendChild(name);
                names.appendChild(row);
            });
            item.appendChild(names);
            list.appendChild(item);
        });
    }

    function renderState() {
        if (!current) {
            showLobby();
            return;
        }
        const room = current.room;
        document.body.classList.add('in-game');
        if (currentRoomId !== room.id) {
            currentRoomId = room.id;
            previousTableCards = new Set();
        }

        $('lobby').hidden = true;
        $('room').hidden = false;
        $('waiting').hidden = room.status !== 'WAITING';
        $('tableWrap').hidden = room.status !== 'PLAYING';
        $('finished').hidden = room.status !== 'FINISHED';
        $('displayControl').hidden = room.status !== 'PLAYING';
        if (room.status !== 'PLAYING') {
            $('displayPanel').hidden = true;
        }

        if (room.status === 'WAITING') {
            renderWaiting();
        } else if (room.status === 'PLAYING') {
            renderSeats();
            renderMySeat();
            renderTable();
            renderDeck();
            renderHand();
            renderStatus();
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
    }

    function renderSeats() {
        const top = $('seatsTop');
        const left = $('seatsLeft');
        const right = $('seatsRight');
        top.innerHTML = '';
        left.innerHTML = '';
        right.innerHTML = '';
        const opponents = current.players.filter(function (player) {
            return player.id !== myId;
        });
        opponents.forEach(function (player, index) {
            const seat = document.createElement('div');
            seat.className = 'seat' + (player.attacker || player.defender ? ' active' : '');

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
                mini.appendChild(makeBack({mini: true}));
            }
            meta.appendChild(mini);
            const info = document.createElement('span');
            info.textContent = player.out ? 'вышел' : player.count + ' карт';
            if (!player.connected) {
                info.textContent += ' · нет связи';
            }
            meta.appendChild(info);
            seat.appendChild(meta);

            seatContainer(opponents.length, index).appendChild(seat);
        });
    }

    function seatContainer(count, index) {
        if (count <= 2) {
            return $('seatsTop');
        }
        if (count === 3) {
            if (index === 0) {
                return $('seatsTop');
            }
            return index === 1 ? $('seatsLeft') : $('seatsRight');
        }
        if (index < 2) {
            return $('seatsTop');
        }
        return index === 2 ? $('seatsLeft') : $('seatsRight');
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
            empty.textContent = current.attackerId === myId
                ? 'Стол пуст'
                : 'Ждём ход от ' + playerName(current.attackerId);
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
            attackEl.classList.add('attack-card');
            if (!previousTableCards.has(pair.attack)) {
                attackEl.classList.add('card-played');
            }
            nextCards.add(pair.attack);
            pairEl.appendChild(attackEl);
            if (pair.defense) {
                const defenseEl = makeCard(pair.defense, {small: true});
                defenseEl.classList.add('defense-card');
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

        let trump = null;
        if (current.trumpCard) {
            trump = makeCard(current.trumpCard, {small: true});
            trump.classList.add(current.deckCount > 0 ? 'trump-under' : 'trump-ghost');
            stack.appendChild(trump);
        }
        if (current.deckCount > 0) {
            const back = makeBack({small: true});
            back.classList.add('deck-card');
            stack.appendChild(back);
        }
        const rotor = document.createElement('div');
        rotor.className = 'deck-rotor';
        rotor.appendChild(stack);
        zone.appendChild(rotor);

        const count = document.createElement('span');
        count.className = 'deck-count';
        count.textContent = 'Колода: ' + current.deckCount;
        zone.appendChild(count);
        if (trump) {
            const label = document.createElement('span');
            label.className = 'deck-label';
            label.textContent = current.deckCount > 0
                ? 'Козырь: ' + cardText(current.trumpCard)
                : 'Козырь был: ' + cardText(current.trumpCard);
            zone.appendChild(label);
        }
    }

    function renderHand() {
        const hand = $('myHand');
        hand.innerHTML = '';
        const cards = sortedHand((current.you && current.you.hand) || []);
        cards.forEach(function (cardId) {
            const playable = isPlayable(cardId);
            const el = makeCard(cardId, {playable: playable, interactive: true});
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
        const passed = current.passed || [];
        const waiting = current.waitingForPass || [];
        const allDefended = current.table.length > 0
            && current.table.every(function (pair) {
                return !!pair.defense;
            });
        const iPassed = passed.indexOf(myId) >= 0;
        const othersMayAttack = !!current.othersMayAttack;
        const attackerName = playerName(current.attackerId);
        passBtn.hidden = !(current.actions && current.actions.pass);
        takeBtn.hidden = !(current.actions && current.actions.take);

        if (current.defenderId === myId) {
            if (!current.table.length) {
                status.textContent = 'Ждём ход от ' + attackerName + '.';
            } else if (selectedPair !== null) {
                status.innerHTML = 'Выберите карту, чтобы отбить <strong>' + cardText(current.table[selectedPair].attack) + '</strong>.';
            } else if (allDefended && !othersMayAttack) {
                status.textContent = 'Все карты отбиты. Ждём, пока ' + attackerName + ' скажет «Бито».';
            } else if (allDefended) {
                status.textContent = 'Все карты отбиты. Ждём «Бито» от атакующих.';
            } else {
                status.innerHTML = 'Вы отбиваетесь. Выберите карту или нажмите «Взять».';
            }
            return;
        }

        if (current.attackerId === myId) {
            if (!current.table.length) {
                status.textContent = 'Ваш ход: выберите карту для атаки.';
            } else if (current.actions && current.actions.pass) {
                status.textContent = current.actions.attack && current.actions.attack.length
                    ? 'Все карты отбиты. Подкиньте карту или нажмите «Бито».'
                    : 'Все карты отбиты. Нажмите «Бито».';
            } else if (iPassed) {
                status.textContent = 'Вы сказали «Бито». Ждём: ' + (waiting.length ? waiting.join(', ') : 'остальных') + '.';
            } else if (allDefended) {
                status.textContent = 'Все карты отбиты. Ждём «Бито»: ' + (waiting.length ? waiting.join(', ') : 'остальных') + '.';
            } else {
                const canThrow = current.actions && current.actions.attack && current.actions.attack.length;
                status.textContent = canThrow
                    ? 'Ваш ход: подкиньте карту того же достоинства.'
                    : 'Ждём, пока защищающийся отобьётся.';
            }
            return;
        }

        if (!othersMayAttack) {
            status.textContent = 'Ждём, пока ' + attackerName + ' сходит или скажет «Бито».';
            return;
        }
        if (current.actions && current.actions.pass) {
            status.textContent = current.actions.attack && current.actions.attack.length
                ? 'Все карты отбиты. Подкиньте карту или нажмите «Бито».'
                : 'Все карты отбиты. Нажмите «Бито».';
        } else if (iPassed) {
            status.textContent = 'Вы сказали «Бито». Ждём: ' + (waiting.length ? waiting.join(', ') : 'остальных') + '.';
        } else if (allDefended) {
            status.textContent = 'Все карты отбиты. Ждём «Бито»: ' + (waiting.length ? waiting.join(', ') : 'остальных') + '.';
        } else {
            const canThrow = current.actions && current.actions.attack && current.actions.attack.length;
            status.innerHTML = 'Ждём ход от <strong>' + escapeHtml(attackerName) + '</strong>.'
                + (canThrow ? ' Можно подкинуть карту.' : '');
        }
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
        document.body.classList.remove('in-game');
        $('lobby').hidden = false;
        $('room').hidden = true;
        $('waiting').hidden = true;
        $('tableWrap').hidden = true;
        $('finished').hidden = true;
        $('displayControl').hidden = true;
        $('displayPanel').hidden = true;
    }

    function leaveRoom() {
        if (send({t: 'leave'})) {
            current = null;
            selectedPair = null;
            showLobby();
        }
    }

    // Системная кнопка «Назад» выводит из-за стола и возвращает в игры.
    function backToGames() {
        if (current) {
            send({t: 'leave'});
            current = null;
            selectedPair = null;
        }
        // Даём WebSocket отправить leave до перехода.
        setTimeout(function () {
            window.location.href = '/app/games';
        }, 120);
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

    // ------------------------------------------------------------ отображение

    function loadDisplay() {
        try {
            const raw = localStorage.getItem(DISPLAY_KEY);
            if (!raw) {
                return;
            }
            const saved = JSON.parse(raw);
            ['trumpRight', 'sortSuits', 'sortRanks'].forEach(function (key) {
                if (typeof saved[key] === 'boolean') {
                    display[key] = saved[key];
                }
            });
        } catch (e) {
            // localStorage может быть недоступен в WebView — остаются настройки по умолчанию
        }
    }

    function saveDisplay() {
        try {
            localStorage.setItem(DISPLAY_KEY, JSON.stringify(display));
        } catch (e) {
            // настройки не критичны для игры
        }
    }

    function syncDisplayInputs() {
        const inputs = {
            optTrumpRight: 'trumpRight',
            optSortSuits: 'sortSuits',
            optSortRanks: 'sortRanks'
        };
        Object.keys(inputs).forEach(function (id) {
            const el = $(id);
            if (el) {
                el.checked = display[inputs[id]];
            }
        });
    }

    function displaySuitValue(suit, trump) {
        if (display.trumpRight && trump && suit === trump) {
            return 99;
        }
        const value = SUIT_ORDER[suit];
        return typeof value === 'number' ? value : 9;
    }

    function sortedHand(cards) {
        const list = cards.slice();
        if (!display.trumpRight && !display.sortSuits && !display.sortRanks) {
            return list;
        }
        const trump = current ? current.trumpSuit : null;
        list.sort(function (a, b) {
            const ca = cardInfo(a);
            const cb = cardInfo(b);
            const ta = !!trump && ca.suit === trump;
            const tb = !!trump && cb.suit === trump;
            if (display.trumpRight && ta !== tb) {
                return ta ? 1 : -1;
            }
            if (display.sortSuits) {
                const sa = displaySuitValue(ca.suit, trump);
                const sb = displaySuitValue(cb.suit, trump);
                if (sa !== sb) {
                    return sa - sb;
                }
            }
            if (display.sortRanks) {
                const ra = RANK_VALUE[ca.rank] || Number(ca.rank);
                const rb = RANK_VALUE[cb.rank] || Number(cb.rank);
                if (ra !== rb) {
                    return ra - rb;
                }
            }
            return 0;
        });
        return list;
    }

    function changeDisplay(key, checked) {
        display[key] = checked;
        saveDisplay();
        if (current && current.room && current.room.status === 'PLAYING') {
            renderHand();
        }
    }

    function makeCard(id, options) {
        const opts = options || {};
        const info = cardInfo(id);
        const el = document.createElement(opts.interactive ? 'button' : 'div');
        if (opts.interactive) {
            el.type = 'button';
        }
        el.className = 'card'
            + (opts.small ? ' small' : '')
            + (opts.playable ? ' playable' : '');

        const img = document.createElement('img');
        img.className = 'card-img';
        img.src = '/cards/' + id + '.png?v=2';
        img.alt = info.rank + ' ' + (SUIT_NAME[info.suit] || info.suit);
        img.draggable = false;
        img.decoding = 'async';
        el.appendChild(img);
        el.setAttribute('aria-label', img.alt);
        return el;
    }

    function makeBack(options) {
        const opts = options || {};
        const el = document.createElement('div');
        el.className = 'card back'
            + (opts.small ? ' small' : '')
            + (opts.mini ? ' mini' : '');
        const img = document.createElement('img');
        img.className = 'card-img';
        img.src = '/cards/back.png?v=2';
        img.alt = 'рубашка';
        img.draggable = false;
        el.appendChild(img);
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

    $('passBtn').addEventListener('click', function () {
        send({t: 'pass'});
    });

    $('takeBtn').addEventListener('click', function () {
        send({t: 'take'});
    });

    $('newGameBtn').addEventListener('click', leaveRoom);

    $('displayBtn').addEventListener('click', function (event) {
        event.stopPropagation();
        const panel = $('displayPanel');
        panel.hidden = !panel.hidden;
    });

    $('displayPanel').addEventListener('click', function (event) {
        event.stopPropagation();
    });

    document.addEventListener('click', function () {
        $('displayPanel').hidden = true;
    });

    $('optTrumpRight').addEventListener('change', function (event) {
        changeDisplay('trumpRight', event.target.checked);
    });

    $('optSortSuits').addEventListener('change', function (event) {
        changeDisplay('sortSuits', event.target.checked);
    });

    $('optSortRanks').addEventListener('change', function (event) {
        changeDisplay('sortRanks', event.target.checked);
    });

    loadDisplay();
    syncDisplayInputs();

    autoJoin = startParam();
    connect();
    loadTop();

    function applySafeArea() {
        if (!tg) {
            return;
        }
        const mobile = tg.platform === 'android' || tg.platform === 'ios';
        let top = mobile ? 56 : 8;
        try {
            const content = tg.contentSafeAreaInset;
            const safe = tg.safeAreaInset;
            top = Math.max(top, (content && content.top) || 0, (safe && safe.top) || 0);
        } catch (e) {
            // старый клиент
        }
        document.documentElement.style.setProperty('--game-safe-top', top + 'px');
    }

    function setupFullscreen() {
        if (!tg) {
            return;
        }
        const mobile = tg.platform === 'android' || tg.platform === 'ios';
        if (!mobile) {
            // На ПК/вебе игру не разворачиваем на весь экран.
            return;
        }
        try {
            if (typeof tg.disableVerticalSwipes === 'function') {
                tg.disableVerticalSwipes();
            }
        } catch (e) {
            // старый клиент Telegram
        }
        if (typeof tg.requestFullscreen !== 'function') {
            return;
        }
        const button = $('fullscreenBtn');
        button.hidden = false;
        button.addEventListener('click', function () {
            try {
                if (tg.isFullscreen) {
                    tg.exitFullscreen();
                } else {
                    tg.requestFullscreen();
                }
            } catch (e) {
                toast('Полноэкранный режим недоступен в этой версии Telegram');
            }
        });
        // Пытаемся сразу развернуть игру; если клиент требует жест — останется кнопка.
        setTimeout(function () {
            try {
                if (!tg.isFullscreen) {
                    tg.requestFullscreen();
                }
            } catch (e) {
                // останется кнопка
            }
        }, 350);
    }

    if (tg) {
        if (typeof tg.ready === 'function') {
            tg.ready();
        }
        const mobile = tg.platform === 'android' || tg.platform === 'ios';
        if (mobile && typeof tg.expand === 'function') {
            tg.expand();
        }
        applySafeArea();
        if (typeof tg.onEvent === 'function') {
            ['contentSafeAreaChanged', 'safeAreaChanged', 'fullscreenChanged', 'viewportChanged'].forEach(function (event) {
                try {
                    tg.onEvent(event, applySafeArea);
                } catch (e) {
                    // событие не поддерживается
                }
            });
        }
        setupFullscreen();
    }

    // Свою кнопку «Назад» не показываем: в Telegram остаётся только системная.
    function removeInjectedBackButton() {
        const button = document.getElementById('app-back-btn');
        if (button) {
            button.remove();
        }
    }
    document.addEventListener('DOMContentLoaded', function () {
        removeInjectedBackButton();
        if (tg && tg.BackButton && typeof tg.BackButton.onClick === 'function') {
            tg.BackButton.onClick(backToGames);
        }
    });
    setTimeout(removeInjectedBackButton, 300);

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
