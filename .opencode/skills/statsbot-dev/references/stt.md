# Распознавание голосовых (STT)

## Схема

Голосовые Telegram — OGG/Opus. Бот скачивает файл через Bot API и отправляет его
на **srv1** (`https://waper2.ru/stt/transcribe`), где работает отдельный
`faster-whisper`-сервис. Аудио никуда во внешние API не уходит.

```
Telegram voice → statsbot (VoiceFileDownloader)
  → POST https://waper2.ru/stt/transcribe (X-STT-Token)
  → ffmpeg → WAV 16k mono → faster-whisper small int8
  → {"text": "..."} → ответ в чат
```

## Что где

- `deploy/stt/app.py` — FastAPI + faster-whisper; `POST /transcribe`, `GET /health`.
- `deploy/stt/stt.service` — systemd на srv1, порт 8091 только на localhost.
- `deploy/stt/nginx-stt.conf` — location `/stt/`, allowlist IP statsbot + токен.
- `VoiceFileDownloader` — `getFile` + скачивание OGG во временный файл.
- `SttClient` — multipart-запрос к srv1.
- `VoiceTranscriptionService` — `NeedProcessMessage`: ставит распознавание в очередь,
  отвечает `🎙 <текст>` реплаем на голосовое, удаляет временный файл и обновляет
  `log.text` записи истории (вместо пустого текста).
- `SttProperties` — `stt.enabled`, `stt.base-url`, `stt.token`, лимиты.

## Настройки

Распознавание включается **по чатам**: настройка `enable_voice`
(«Распознавание голосовых») в `/app/chat-settings/{chatId}`. По умолчанию она
выключена — голосовые не обрабатываются, пока админ чата её не включит.

```properties
stt.enabled=true
stt.base-url=https://waper2.ru/stt
stt.token=<секрет>
stt.timeout-seconds=120
stt.max-duration-seconds=60
```

Токен хранится в `/etc/stt.env` на srv1 и в `config/application-prod.properties`
на statsbot (не в git). IP statsbot — `89.22.228.164`; nginx пускает только его.

## Модель

srv1: 4 CPU, 7.5 ГБ RAM, без GPU. Выбрана `faster-whisper small`, `compute_type=int8`,
4 CPU-потока: компромисс скорость/качество для коротких голосовых. Модель кэшируется
в `/var/lib/stt` (~460 МБ). Один воркер и `asyncio.Lock` — запросы идут последовательно,
чтобы не раздувать память.

## Ограничения

- Голосовое до 60 секунд; более длинные бот не отправляет.
- Нужен `ffmpeg` на srv1.
- В группах с privacy mode бот получает не все голосовые — только реплаи/упоминания.
- При недоступности srv1 бот отвечает «Не удалось распознать речь».
- Модель small может ошибаться на шумной/быстрой речи; при необходимости меняется
  `STT_MODEL` (medium/large) и лимиты RAM.
