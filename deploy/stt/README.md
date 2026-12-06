# STT на srv1

Локальное распознавание голосовых для statsbot: **faster-whisper small, int8, CPU**.
Сервер srv1: 4 CPU, 7.5 ГБ RAM, без GPU — этого достаточно для коротких голосовых.

## Установка на srv1

```bash
apt-get update
apt-get install -y ffmpeg python3-venv
useradd --system --home /opt/stt --shell /usr/sbin/nologin stt || true
mkdir -p /opt/stt /var/lib/stt
chown -R stt:stt /opt/stt /var/lib/stt

# файлы из этого каталога -> /opt/stt
cp app.py requirements.txt /opt/stt/
python3 -m venv /opt/stt/venv
/opt/stt/venv/bin/pip install --upgrade pip
/opt/stt/venv/bin/pip install -r /opt/stt/requirements.txt
chown -R stt:stt /opt/stt

# токен
TOKEN=$(openssl rand -hex 24)
cat >/etc/stt.env <<EOF
STT_TOKEN=$TOKEN
STT_MODEL=small
STT_LANGUAGE=ru
STT_THREADS=4
STT_CACHE=/var/lib/stt
STT_MAX_BYTES=26214400
HOME=/var/lib/stt
HF_HOME=/var/lib/stt/hf
HF_XET_CACHE=/var/lib/stt/xet
XDG_CACHE_HOME=/var/lib/stt/.cache
EOF
chmod 600 /etc/stt.env
mkdir -p /var/lib/stt/hf /var/lib/stt/xet /var/lib/stt/.cache
chown -R stt:stt /var/lib/stt

cp stt.service /etc/systemd/system/stt.service
systemctl daemon-reload
systemctl enable --now stt
systemctl status stt --no-pager

# nginx: вставить location из nginx-stt.conf в server waper2.ru
nginx -t && systemctl reload nginx
```

Первый старт скачивает модель `Systran/faster-whisper-small` (~500 МБ) в `/var/lib/stt`.

## Проверка

С srv1:

```bash
curl -s http://127.0.0.1:8091/health
```

С statsbot (токен из `/etc/stt.env`):

```bash
curl -sS -X POST https://waper2.ru/stt/transcribe \
  -H "X-STT-Token: $TOKEN" \
  -F "file=@voice.ogg"
```

## Ограничения

- Один воркер и один lock: запросы обрабатываются последовательно, чтобы не раздувать RAM.
- До 25 МБ и до ~60 секунд на голосовое (ограничение statsbot).
- Доступ закрыт allowlist-ом nginx (89.22.228.164) и токеном.
