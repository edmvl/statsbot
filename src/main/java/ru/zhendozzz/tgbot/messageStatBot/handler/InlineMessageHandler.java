package ru.zhendozzz.tgbot.messageStatBot.handler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.inlinequery.InlineQuery;
import org.telegram.telegrambots.meta.api.objects.inlinequery.inputmessagecontent.InputTextMessageContent;
import org.telegram.telegrambots.meta.api.objects.inlinequery.result.InlineQueryResult;
import org.telegram.telegrambots.meta.api.objects.inlinequery.result.InlineQueryResultArticle;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import ru.zhendozzz.tgbot.messageStatBot.app.MyTelegramBot;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakPlayer;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakRoom;
import ru.zhendozzz.tgbot.messageStatBot.durak.DurakService;
import ru.zhendozzz.tgbot.messageStatBot.repo.LogRepo;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.BotCommands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

@Slf4j
@Component
public class InlineMessageHandler implements Handler<Update> {
    private MyTelegramBot tgBot;
    private final LogRepo logRepo;
    private final DurakService durakService;

    @Value("${telegram.bot.username}")
    private String botUsername;

    public InlineMessageHandler(LogRepo logRepo, DurakService durakService) {
        this.logRepo = logRepo;
        this.durakService = durakService;
    }

    @Override
    public void choose(Update update) {
        InlineQuery message = update.getInlineQuery();
        String query = message.getQuery();
        if (query.isEmpty()) {
            return;
        }
        if (query.startsWith("durak_")) {
            answer(message, durakInvite(query.substring("durak_".length())));
            return;
        }
        List<InlineQueryResultArticle> list = Arrays.stream(BotCommands.values()).map(command -> InlineQueryResultArticle.builder()
                .id(command.getCommand())
                .title(command.getCommand())
                .description(command.getExplainer())
                .inputMessageContent(InputTextMessageContent.builder()
                        .messageText(command.getCommand())
                        .build())
                .build()
        ).filter(Objects::nonNull).toList();

        List<InlineQueryResult> results = new ArrayList<>(list);
        answer(message, results);
    }

    /** Инлайн-приглашение в дурака: пользователь выбирает чат, бот даёт кнопку на стол. */
    private List<InlineQueryResult> durakInvite(String roomId) {
        DurakRoom room = durakService.find(roomId);
        if (Objects.isNull(room) || room.status != DurakRoom.Status.WAITING) {
            return List.of();
        }
        DurakPlayer creator = room.player(room.creatorId);
        String creatorName = Objects.isNull(creator) ? "Игрок" : creator.name;
        String bot = Objects.toString(botUsername, "").replace("@", "");
        String link = "https://t.me/" + bot + "?startapp=durak_" + roomId;

        InlineKeyboardButton button = new InlineKeyboardButton();
        button.setText("Открыть стол");
        button.setUrl(link);
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        markup.setKeyboard(List.of(List.of(button)));

        String text = "🎴 " + creatorName + " приглашает в дурака.\n"
                + "Стол: " + room.name + " (" + room.players.size() + "/" + room.maxPlayers + ").\n"
                + "Присоединиться: " + link;
        InlineQueryResultArticle article = InlineQueryResultArticle.builder()
                .id("durak_" + roomId)
                .title("Дурак: " + room.name)
                .description(creatorName + " приглашает · " + room.players.size() + "/" + room.maxPlayers)
                .inputMessageContent(InputTextMessageContent.builder()
                        .messageText(text)
                        .disableWebPagePreview(true)
                        .build())
                .replyMarkup(markup)
                .build();
        return List.of(article);
    }

    private void answer(InlineQuery message, List<InlineQueryResult> results) {
        AnswerInlineQuery answer = new AnswerInlineQuery();
        answer.setInlineQueryId(message.getId());
        answer.setResults(results);
        answer.setCacheTime(1); // Время кэширования в секундах
        try {
            tgBot.execute(answer);
        } catch (TelegramApiException e) {
            log.error(e.getMessage());
        }
    }

    @Autowired
    public void setMyTelegramBot(MyTelegramBot tgBot) {
        this.tgBot = tgBot;
    }
}
