package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Раздел «Игры»: меню с квестами, дураком и граффити. */
@Controller
public class GamesController {

    @GetMapping("/app/games")
    public String games() {
        return "games";
    }
}
