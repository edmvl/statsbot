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
}
