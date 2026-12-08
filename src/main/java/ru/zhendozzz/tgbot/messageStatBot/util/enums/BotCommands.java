package ru.zhendozzz.tgbot.messageStatBot.util.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Stream;

public enum BotCommands {

    START_COMMAND("/start", ""),
    COMMANDS(".команды", "Показать все доступные команды"),
    ADD_CUSTOM_COMMAND(".добавитькоманду", "Добавить кастомную команду за 10 звёзд: .добавитькоманду имя текст"),
    GET_CHATTY(".топ", "Топ 10 за день"),
    GET_WEEK_STATS(".неделя", "Статистика за неделю"),
    ADD_WORD(".цензура", "Добавить слово в список удаляемых"),
    GET_CHATTY_DAYS(".дни", "статистика по дням"),
    CHALLANGE_REGISTRATION("/reg", "зарегистрировться на розыгрыш"),
    TRIP(".поездки", "Посмотреть лог чата попутчиков"),
    REMINDER(".запомнить", "Создать напоминание, для использования необходимо выполнить команду реплаем на сообщении"),
    REMOVE_REMINDER(".забыть", "Удалить напоминание, для использования необходимо выполнить команду на упоминаемом сообшении"),
    QUIZ(".викторина", "Запустить викторину"),
    FEEDBACK(".связь", "Связаться с администратором"),
    INTERESTED(".следить", "Подписаться на сообщения пользователя"),
    BAN(".бан", "Заблокировать пользователя, ответив на его сообщение"),
    PREDICTION(".предсказание", "Открыть печенье с предсказанием"),
    SEND_TO_CHAT(".вчат", "Написать в чат"),
    STATUS(".статус", "Проверить статус пользователя в канале поездок"),
    STICKER(".стикер", "Сделать стикер из сообщения, можно указать эмодзи: .стикер 😍 (только админам бота)"),
    MARRIAGE(".брак", "Поженить двух участников: .брак @ник1 @ник2 (только админ чата)"),
    DIVORCE(".развод", "Расторгнуть брак: .развод (супруг) или .развод @ник1 @ник2 (админ)"),
    ;

    @Getter
    private final String command;
    @Getter
    private final String explainer;

    BotCommands(String command, String explainer) {
        this.command = command;
        this.explainer = explainer;
    }

    /** Сообщение начинается с команды бота (включая названия знаков зодиака). */
    public static boolean isCommand(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        // Настраиваемые действия чата (.погладить, .обнять и т.п.) заранее неизвестны,
        // поэтому пропускаем в обработчики любые команды с точкой: каждый сервис
        // сам проверит свой префикс.
        if (normalized.startsWith(".")) {
            return true;
        }
        return Stream.concat(
                        Arrays.stream(values()).map(BotCommands::getCommand),
                        Arrays.stream(HoroscopeEnum.values()).map(HoroscopeEnum::getName))
                .map(command -> command.toLowerCase(Locale.ROOT))
                .anyMatch(normalized::startsWith);
    }
}
