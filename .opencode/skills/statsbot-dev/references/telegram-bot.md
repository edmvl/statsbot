# Telegram-бот: апдейты, команды, ограничения API

## Пайплайн апдейтов

`MyTelegramBot` (long polling) → `DefaultProcessor.process`:

```java
if (update.hasPreCheckoutQuery()) executePreCheckoutQuery(update);
if (update.hasMessage() || update.hasEditedMessage()) executeMessage(update);
if (update.hasInlineQuery()) executeInlineMessage(update);
```

`MessageHandler.choose`:

- берёт `update.getMessage()`, если пусто — `update.getEditedMessage()` (флаг `edited`);
- отбрасывает сообщения самого бота (`isOwnBot`, по `telegram.bot.username`);
- определяет служебные события (`isServiceMessage`) и файл (`getFile` по типам
  PHOTO/DOCUMENT/STICKER/VIDEO_NOTE/VIDEO/VOICE/ANIMATION/AUDIO);
- собирает `MessageDTO` (`chatId`, `chatName`, `messageId`, `replyMessageId`, `dateTime`,
  `userId/имя/ник`, `userText`, `file`, `serviceMessage`, `edited`, `editDateTime`);
- если текст начинается с команды **и сообщение не правка** — вызывает все
  `CommandExecutable`;
- затем — все `NeedProcessMessage` (лог, юзеры, участники, фильтр, уведомление, оплата).

Текст служебных событий («Вступил(а) в чат», «Изменил(а) название чата: …» и т.п.)
формируется в `MessageHandler.resolveText`.

## Команды (`util/enums/BotCommands`)

| Команда | Кто обрабатывает |
|---|---|
| `/start` | `HelpService` (справка; новые команды добавлять сюда же) |
| `.топ`, `.неделя`, `.дни` | `StatsService` |
| `.запомнить`, `.забыть` | `RemindService` |
| `.викторина` | `QuizService` |
| `.бан` | `BanCommandService` |
| `.предсказание` | `PredictionService` |
| `.статус` | `UserStatusService` (статус в канале поездок через `getChatMember`) |
| `.погладить` и др. | `ChatActionService` — настраиваемые действия чата |
| `.брак`, `.развод` | `MarriageService` — браки, свидетельство A4, топ-3 браков |
| `.команды` | `CommandsListService` — статические, действия и свои кастомные; админские скрыты |
| `.добавитькоманду` | `CustomCommandService` — 10 ⭐, супер-админу бесплатно |
| `.удалитьмои` | `DeleteMyMessagesService` — удалить свои сообщения (10 ⭐, админам бесплатно) |
| `.графити` | `GraffitiCommandService` — кнопка запуска Mini App «Граффити» |

Новая команда = `BotCommands` + `@Service implements CommandExecutable` (подхватывается
автоматически) + строка в `HelpService` + тест.

## Розыгрыши

- Запуск — из Mini App (`/app/challenges/start`); `ChallengeService.start` отправляет
  сообщение с датой/временем окончания и inline-кнопкой «Участвовать»
  (`callback_data = challenge_reg:<id>`).
- Нажатие обрабатывает `ChallengeService.handleCallback`, регистрирует пользователя и
  отвечает через `answerCallbackQuery(..., showAlert=true)` — всплывающее
  «Вы зарегистрированы» / «Вы уже зарегистрированы».
- Когда розыгрыш завершается, `finish` удаляет анонс с кнопкой (`challenge.message_id`,
  миграция V37) и только потом публикует итог/победителя.
- Команда `/reg` больше не используется.

## Действия чата

Админ чата на `/app/chat-settings/{chatId}` добавляет пары «действие / форма»:
`погладить` / `погладил`. Они лежат в `chat_action` (миграция V34), по уникальному
`(chat_id, action_name)`.

- `BotCommands.isCommand` считает потенциальной командой любой текст, начинающийся
  с `.`, потому что имена действий заранее неизвестны; каждый `CommandExecutable`
  сам проверяет свой префикс.
- `ChatActionService` находит действие по началу текста (регистронезависимо,
  граница — пробел/@), определяет получателя: автор сообщения в reply, `text_mention`
  или `@username` через `users`; отвечает «Имя Фамилия <форма> Имя Фамилия».
- Без получателя бот подсказывает: ответить на сообщение или указать `@ник`.
- Служебные команды (`топ`, `статус`, `бан`, …) действиями перекрыть нельзя.

## Браки

- `.брак @ник1 @ник2` — только админ чата (`ChatAdminService`: супер-админ, админ
  бота из `settings` или живой creator/administrator Telegram).
  Оба участника должны резолвиться (text_mention, база `users` или `getChat` по @нику).
- Активный брак хранится в `marriage` (миграция V35): id участников, имена/ники на
  момент брака, `married_at`, `divorced_at`, `created_by`. Один участник — один
  активный брак в чате.
- `MarriageCertificateService` рисует A4 1240×1754 (150 dpi): рамка, кольца, имена,
  ники, дата, печать; `MarriageService` отправляет PNG через `sendMediaFiles`.
- `.развод` без аргументов — супруг разводит свой брак; админ может указать
  `@ник1 @ник2` (пара) или одного супруга. Расторгнутый брак остаётся в БД с
  `divorced_at`, но в топ не попадает.
- `.топ` и `.неделя` после топа болтунов добавляют топ-3 активных браков:
  «Имя и Имя — N дней» (самые старые сверху). Если браков нет — блок не выводится.

## Кастомные команды и звёзды

- `.команды` (`CommandsListService`) отдаёт статические команды, действия чата и
  **свои** оплаченные кастомные команды; длинный список режется на части по 3500.
- `.добавитькоманду имя текст` (`CustomCommandService`) создаёт
  `custom_command_order` (PENDING) и ссылку на счёт в 10 ⭐ (`createInvoiceLink`,
  payload `cc:<id>`). Пока счёт не оплачен, имя занято только этим pending-заказом.
- `pre_checkout_query` маршрутизирует `DefaultProcessor`: payload `cc:` →
  `CustomCommandService`, остальное → `AdPaymentService`. `AdPaymentService`
  успешную оплату `cc:` пропускает.
- После `successful_payment` создаётся `custom_command`, заказ становится PAID;
  команда доступна **только оплатившему** (проверка `created_by` при вызове),
  ответ — сохранённый текст.
- Имена: буквы/цифры/`_`/`-`, до 32, не пересекаются со статическими командами,
  действиями чата и другими кастомными командами.

## Удаление своих сообщений

- `.удалитьмои` (`DeleteMyMessagesService`) спрашивает подтверждение inline-кнопками.
- Обычному пользователю — 10 ⭐; супер-админ и админы чата (`ChatAdminService`)
  удаляют бесплатно.
- После «Да» админ сразу запускает удаление, обычный пользователь получает счёт
  (`delete_my_messages_order`, payload `dm:<id>`, 10 ⭐). После `successful_payment`
  заказ становится PAID и удаление стартует.
- Бот берёт `message_id` пользователя из `log` (без `deleted`, не bot),
  удаляет в фоне по одному с паузой 60 мс, успешные помечает `deleted=true`.
- Итог: сколько удалено и сколько не удалось (старые сообщения/нет права
  `can_delete_messages`). Команда сама тоже удаляется и помечается, чтобы не считаться
  ошибкой.

## Клавиатуры

`KeyboardUtils.getKeyboardMessage(...)` — inline-кнопка **`web_app`** (открывает Mini
App с `initData`). **Работает только в личных чатах**; в группах/каналах Telegram
вернёт `BUTTON_TYPE_INVALID`.

Поэтому в чаты/каналы: либо обычный текст со ссылкой (кликабельна), либо inline-кнопка
`url` (`InlineKeyboardButton.setUrl`). Пример: сообщение о бане в канал поездок —
текст + ссылка на жалобу.

## Реклама и Telegram Stars

- `CreateInvoiceLink` с валютой `XTR` и **пустым** `provider_token`.
- Библиотека 6.9.x не принимает пустой токен → используется наследник
  `StarsInvoiceLink` с переопределённым `validate()`.
- Поток: предложение (`PENDING`) → одобрение админом (`APPROVED`) → оплата (`ACTIVE`,
  `payment_charge_id`, `stars_paid`) → показ по расписанию (`Job.adsWeekdays/adsWeekends`)
  → сверка через `reconcileAds`.
- Предоплата подтверждается в `AdPaymentService.confirmPreCheckout`, факт оплаты —
  по `successful_payment` в `processMessage`.
- Объявление: до 3 вложений, 100 ⭐/день, только в чатах с `enable_ads`.

## Жалобы, баны, уведомления

- Жалоба: `feedback` (+ вложения `{upload-dir}/{feedbackId}`), переписка — `feedback_chat`
  (вложения `fc-{commentId}`), `close_reason`, `closed_at`, `target_user_id`.
- Бан из Mini App: `banChatMember` → запись в `banned_user` (+ `feedback_id`) →
  сообщение в канал поездок со ссылкой на жалобу → жалоба закрывается.
- `BanNotificationService`: если пишет забаненный — предупреждение в личку не чаще раза
  в час; ссылка на жалобу добавляется только при наличии `feedback_id`.
- У жалоб есть публичный просмотр (см. `miniapp.md`), у банов — только админ-список.

## Ограничения Bot API (не тратить время)

| Чего нет | Следствие |
|---|---|
| Списка забаненных участников | `banned_user` ведётся в БД; импорт — вручную/миграцией |
| Событий удаления сообщений | «удалено» ставим только когда бот удалил сам (фильтр слов) |
| `web_app`-кнопок в группах/каналах | в чаты — текст или `url`-кнопка |
| Доступа к истории чата | бот видит только новые сообщения |

Правки сообщений **есть** (`edited_message`), у них `message.getDate()` — время
отправки исходного сообщения, `message.getEditDate()` — время правки.

## Ведение лога сообщений

- `log` — последняя версия сообщения; `message_id` (Telegram id), `edited_at`,
  `deleted`.
- `log_edit` — предыдущие версии (`log_id`, `text`, `filetype`, `file`, `edited_at`).
- Правка: старая версия в `log_edit`, новая — в `log`. Если строка не найдена по
  `message_id` (сообщение сохранено до V15), ищем по `(chat_id, user_id, date_time)`
  и проставляем `message_id`.
- Удаление ботом помечает `deleted = true` (`LogService.markDeleted`).
- В истории (`/app/chat/{id}`) и на `/app/trips` показываются бейджи и кнопка
  «История изменений (N)».

## Фильтр слов

Управление — только в настройках чата (`/app/chat-settings/{chatId}`):
- переключатель `enable_word_filter` (по умолчанию включён);
- список слов этого чата, добавление и удаление.

`WordsFilterService.deleteByFilter` удаляет сообщения со словами из списка чата и (в
канале поездок) со ссылками. Ссылки на карточки поездок findTrip
(`poputka21.ru/trips/{id}`, `poputka.zhendozzz.ru/trips/{id}`) — исключение, такие
сообщения не удаляются. Если в сообщении есть и разрешённая, и другая ссылка, оно всё
равно удаляется. Не трогает супер-админа, админов чата и анонимных админов
(`GroupAnonymousBot`, `senderChat`). После удаления ставит пометку в лог. Команды
`.цензура` больше нет; слова хранятся в `words` с `chat_id` (V39).

## API уведомлений для srv1

`/api/notify/**` закрыт списком доверенных IP (`notify.allowed-ips`, по умолчанию srv1)
и опциональным заголовком `X-Notify-Token`. Используется findTrip и VK-ботом.

- `POST /api/notify/trip-post` `{text}` — отправить пост в канал поездок и вернуть
  `chatId`/`messageId`.
- `POST /api/notify/trip-edit` `{chatId,messageId,text}` — изменить текст поста;
  `404 message not found`, если сообщение удалено или недоступно.
- `POST /api/notify/tg-delete` `{chatId,messageId}` — удалить пост.
- `POST /api/notify/superadmin` — отправить сообщение супер-админу.
- `GET /api/notify/open` — HTML-переходник в приложение VK.
