package com.forgather.global.external.discord.dto;

import java.util.List;

public record DiscordWebhookRequest(
    List<Embed> embeds
) {

    public record Embed(
        String title,
        String description,
        int color
    ) {
    }
}
