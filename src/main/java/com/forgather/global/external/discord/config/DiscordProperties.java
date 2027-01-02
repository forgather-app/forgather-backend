package com.forgather.global.external.discord.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * webhookUrl이 비어 있으면 알림을 보내지 않는다.
 */
@ConfigurationProperties(prefix = "discord")
public record DiscordProperties(
    @DefaultValue("") String webhookUrl
) {
}
