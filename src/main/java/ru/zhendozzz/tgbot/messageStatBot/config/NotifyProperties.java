package ru.zhendozzz.tgbot.messageStatBot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Настройки приёма уведомлений от доверенных сервисов (VK-бот).
 * По умолчанию пускаем только srv1 (176.193.70.219); при заданном
 * {@code notify.service-token} дополнительно требуется заголовок X-Notify-Token.
 */
@Component
@ConfigurationProperties(prefix = "notify")
public class NotifyProperties {

    private List<String> allowedIps = new ArrayList<>(List.of("176.193.70.219"));

    private String serviceToken = "";

    /** Публичный адрес страницы-переходника в приложение VK. */
    private String openUrl = "https://api.zhendozzz.ru/api/notify/open";

    /** Короткое имя сообщества для deep link. */
    private String vkScreenName = "urmarytrip";

    public List<String> getAllowedIps() {
        return allowedIps;
    }

    public void setAllowedIps(List<String> allowedIps) {
        this.allowedIps = allowedIps;
    }

    public String getServiceToken() {
        return serviceToken;
    }

    public void setServiceToken(String serviceToken) {
        this.serviceToken = serviceToken;
    }

    public String getOpenUrl() {
        return openUrl;
    }

    public void setOpenUrl(String openUrl) {
        this.openUrl = openUrl;
    }

    public String getVkScreenName() {
        return vkScreenName;
    }

    public void setVkScreenName(String vkScreenName) {
        this.vkScreenName = vkScreenName;
    }
}
