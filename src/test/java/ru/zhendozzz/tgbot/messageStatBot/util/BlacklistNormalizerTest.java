package ru.zhendozzz.tgbot.messageStatBot.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BlacklistNormalizerTest {

    @Test
    void normalizesPhoneAndExtractsFromMessage() {
        assertThat(BlacklistNormalizer.normalizePhone("8 (912) 345-67-89"))
                .isEqualTo("9123456789");
        assertThat(BlacklistNormalizer.extractPhones("звони 8 (912) 345-67-89 или +7 999 111-22-33"))
                .contains("9123456789", "9991112233");
        assertThat(BlacklistNormalizer.extractPhones("8.912.345.67.89"))
                .contains("9123456789");
        assertThat(BlacklistNormalizer.normalizePhone("+7 912 345 67 89"))
                .isEqualTo(BlacklistNormalizer.normalizePhone("89123456789"));
    }

    @Test
    void normalizesCarAndMatchesIdToken() {
        assertThat(BlacklistNormalizer.normalizeCar("а123вс 116"))
                .isEqualTo("А123ВС116");
        assertThat(BlacklistNormalizer.normalizeCar("A123BC116"))
                .isEqualTo("А123ВС116");
        assertThat(BlacklistNormalizer.mentionsId("его ID 123456789", "123456789")).isTrue();
        assertThat(BlacklistNormalizer.mentionsId("его ID 1234567890", "123456789")).isFalse();
    }
}
