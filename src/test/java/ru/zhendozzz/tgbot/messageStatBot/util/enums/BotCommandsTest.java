package ru.zhendozzz.tgbot.messageStatBot.util.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BotCommandsTest {

    @Test
    void detectsCommandsAndHoroscopes() {
        assertThat(BotCommands.isCommand(".топ")).isTrue();
        assertThat(BotCommands.isCommand("  .СТАТУС  ")).isTrue();
        assertThat(BotCommands.isCommand("/start")).isTrue();
        assertThat(BotCommands.isCommand(".погладить")).isTrue();
        assertThat(BotCommands.isCommand(".брак")).isTrue();
        assertThat(BotCommands.isCommand(".развод")).isTrue();
        assertThat(BotCommands.isCommand(".команды")).isTrue();
        assertThat(BotCommands.isCommand(".добавитькоманду")).isTrue();
        assertThat(BotCommands.isCommand("Овен")).isTrue();
        assertThat(BotCommands.isCommand("привет, соседи")).isFalse();
        assertThat(BotCommands.isCommand(null)).isFalse();
        assertThat(BotCommands.isCommand("   ")).isFalse();
    }
}
