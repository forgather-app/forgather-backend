package com.forgather.global.external.discord;

import java.net.URI;
import java.util.List;

import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import com.forgather.global.external.ExternalCalls;
import com.forgather.global.external.ExternalOperation;
import com.forgather.global.external.discord.config.DiscordProperties;
import com.forgather.global.external.discord.dto.DiscordWebhookRequest;
import com.forgather.global.external.exception.ExternalApiException;
import com.forgather.global.ops.OpsLevel;
import com.forgather.global.ops.OpsMessage;
import com.forgather.global.ops.OpsNotifier;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class DiscordOpsNotifier implements OpsNotifier {

    private static final int MAX_TITLE_LENGTH = 256;
    private static final int MAX_DESCRIPTION_LENGTH = 4096;
    private static final String ELLIPSIS = "…";
    private static final int INFO_COLOR = 0x3498DB;
    private static final int WARN_COLOR = 0xFEE75C;
    private static final int ERROR_COLOR = 0xED4245;

    private final RestClient restClient;
    private final DiscordProperties properties;
    private final String environmentName;

    public DiscordOpsNotifier(
        RestClient restClient,
        DiscordProperties properties,
        Environment environment
    ) {
        this.restClient = restClient;
        this.properties = properties;
        this.environmentName = String.join(",", environment.getActiveProfiles());
    }

    @Async("taskExecutor")
    @Override
    public void sendAsync(OpsMessage message) {
        if (!StringUtils.hasText(properties.webhookUrl())) {
            return;
        }
        try {
            send(message);
        } catch (RuntimeException e) {
            logFailure(message, e);
        }
    }

    private void send(OpsMessage message) {
        // 문자열로 넘기면 토큰이 포함된 경로가 http.client.requests 메트릭의 uri 태그에 남으므로 URI로 변환한다.
        URI uri = URI.create(properties.webhookUrl());
        DiscordWebhookRequest request = toRequest(message);
        ExternalCalls.execute(ExternalOperation.DISCORD_OPS_NOTIFY, () ->
            restClient.post()
                .uri(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .toBodilessEntity());
    }

    /**
     * 연결 실패나 URL 형식 오류의 원인 예외에는 토큰이 포함된 웹훅 URL이 들어 있어 예외 객체를 로그에 넘기지 않는다.
     */
    private void logFailure(OpsMessage message, RuntimeException e) {
        String reason = e instanceof ExternalApiException ? e.getMessage() : e.getClass().getSimpleName();
        log.warn("운영 알림 전송에 실패했습니다. title: {}, 원인: {}", message.title(), reason);
    }

    private DiscordWebhookRequest toRequest(OpsMessage message) {
        String title = "[%s] %s".formatted(environmentName, message.title());
        return new DiscordWebhookRequest(List.of(new DiscordWebhookRequest.Embed(
            truncate(title, MAX_TITLE_LENGTH),
            truncate(message.body(), MAX_DESCRIPTION_LENGTH),
            toColor(message.level()))));
    }

    private String truncate(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        int end = maxLength - ELLIPSIS.length();
        if (Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end) + ELLIPSIS;
    }

    private int toColor(OpsLevel level) {
        return switch (level) {
            case INFO -> INFO_COLOR;
            case WARN -> WARN_COLOR;
            case ERROR -> ERROR_COLOR;
        };
    }
}
