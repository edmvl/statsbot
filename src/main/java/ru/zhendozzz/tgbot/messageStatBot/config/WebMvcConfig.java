package ru.zhendozzz.tgbot.messageStatBot.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final SuperAdminAuthInterceptor superAdminAuthInterceptor;
    private final ChatAdminAuthInterceptor chatAdminAuthInterceptor;
    private final BlockedUserInterceptor blockedUserInterceptor;

    public WebMvcConfig(
            SuperAdminAuthInterceptor superAdminAuthInterceptor,
            ChatAdminAuthInterceptor chatAdminAuthInterceptor,
            BlockedUserInterceptor blockedUserInterceptor
    ) {
        this.superAdminAuthInterceptor = superAdminAuthInterceptor;
        this.chatAdminAuthInterceptor = chatAdminAuthInterceptor;
        this.blockedUserInterceptor = blockedUserInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Глобальная блокировка Mini App проверяется раньше админских прав.
        registry.addInterceptor(blockedUserInterceptor)
                .addPathPatterns("/app/**");

        // Страницы конкретного чата: супер-админ или администратор этого чата.
        registry.addInterceptor(chatAdminAuthInterceptor)
                .addPathPatterns("/app/chats", "/app/chats/**", "/app/chat/**",
                        "/app/chat-settings/**", "/app/chat-admins/**", "/app/challenges/**");

        // Общие админские разделы остаются только для супер-админа.
        // Личные сообщения боту — тоже интимный раздел, доступен только супер-админу.
        registry.addInterceptor(superAdminAuthInterceptor)
                .addPathPatterns("/app/subscriptions", "/app/ads", "/app/blocked-users",
                        "/app/dms", "/app/dm/**", "/app/summary/**",
                        "/api/ads", "/api/ads/**");
    }
}
