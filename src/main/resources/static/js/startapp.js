// Переход из приглашения в дурака: Telegram открывает Mini App на главной странице,
// а параметр startapp нужно превратить в конкретную игровую страницу.
(function () {
    'use strict';

    function startParam() {
        try {
            var unsafe = window.Telegram && window.Telegram.WebApp
                ? window.Telegram.WebApp.initDataUnsafe
                : null;
            if (unsafe && unsafe.start_param) {
                return String(unsafe.start_param);
            }
        } catch (e) {
            // ignore
        }
        try {
            var fromHash = new URLSearchParams(location.hash.replace(/^#/, ''));
            var hashParam = fromHash.get('tgWebAppStartParam');
            if (hashParam) {
                return hashParam;
            }
            var fromQuery = new URLSearchParams(location.search).get('startapp')
                || new URLSearchParams(location.search).get('tgWebAppStartParam');
            if (fromQuery) {
                return fromQuery;
            }
        } catch (e) {
            // ignore
        }
        return null;
    }

    function isEntryPage() {
        return location.pathname === '/'
            || location.pathname === '/app'
            || location.pathname === '/app/';
    }

    /**
     * До перехода на другую страницу нужно сохранить подпись Telegram в cookie:
     * редирект теряет hash с tgWebAppData, а сервер доверяет только cookie.
     */
    function ensureAuthCookie() {
        try {
            if (new URLSearchParams(location.search).get('_auth')) {
                return true;
            }
        } catch (e) {
            // ignore
        }
        try {
            var data = window.Telegram && window.Telegram.WebApp
                ? window.Telegram.WebApp.initData
                : '';
            if (!data) {
                return false;
            }
            var secure = location.protocol === 'https:' ? '; secure' : '';
            document.cookie = 'tg_webapp_auth=' + data + '; path=/; samesite=lax' + secure;
            return document.cookie.indexOf('tg_webapp_auth=') !== -1;
        } catch (e) {
            return false;
        }
    }

    function redirect() {
        if (!isEntryPage()) {
            return false;
        }
        var param = startParam();
        if (!param) {
            return false;
        }
        var url;
        if (param.indexOf('durak_') === 0) {
            var roomId = param.substring('durak_'.length);
            if (!roomId || !ensureAuthCookie()) {
                return false;
            }
            url = '/app/durak?room=' + encodeURIComponent(roomId);
        } else if (param.indexOf('graffiti_') === 0) {
            if (!ensureAuthCookie()) {
                return false;
            }
            url = '/app/graffiti';
        } else if (param === 'blacklist') {
            if (!ensureAuthCookie()) {
                return false;
            }
            url = '/app/blacklist';
        } else {
            return false;
        }
        try {
            var auth = new URLSearchParams(location.search).get('_auth');
            if (auth) {
                url += (url.indexOf('?') >= 0 ? '&' : '?') + '_auth=' + encodeURIComponent(auth);
            }
        } catch (e) {
            // ignore
        }
        location.replace(url);
        return true;
    }

    if (redirect()) {
        return;
    }
    // initDataUnsafe может заполниться чуть позже — ждём недолго.
    var attempts = 0;
    var timer = setInterval(function () {
        attempts++;
        if (redirect() || attempts >= 30) {
            clearInterval(timer);
        }
    }, 300);
})();
