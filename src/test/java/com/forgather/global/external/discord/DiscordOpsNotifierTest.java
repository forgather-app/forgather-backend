package com.forgather.global.external.discord;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.io.IOException;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forgather.global.external.discord.config.DiscordProperties;
import com.forgather.global.ops.OpsLevel;
import com.forgather.global.ops.OpsMessage;
import com.forgather.global.ops.OpsNotifier;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;

@ExtendWith(OutputCaptureExtension.class)
class DiscordOpsNotifierTest {

    private static final String WEBHOOK_PATH = "/api/webhooks/123/test-webhook-token";
    private static final OpsMessage MESSAGE = new OpsMessage(OpsLevel.INFO, "제목", "내용");

    private WireMockServer wireMock;

    @BeforeEach
    void setUp() {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        wireMock.start();
        wireMock.stubFor(post(urlEqualTo(WEBHOOK_PATH)).willReturn(aResponse().withStatus(204)));
    }

    @AfterEach
    void tearDown() {
        wireMock.stop();
    }

    @DisplayName("레벨별 색상과 환경명을 붙여 웹훅으로 전송한다")
    @ParameterizedTest
    @CsvSource({"INFO, 3447003", "WARN, 16705372", "ERROR, 15548997"})
    void sendWithLevelColorAndEnvironment(OpsLevel level, int color) {
        // when
        notifier().sendAsync(new OpsMessage(level, "제목", "내용"));

        // then
        wireMock.verify(1, postRequestedFor(urlEqualTo(WEBHOOK_PATH)).withRequestBody(equalToJson("""
            {"embeds": [{"title": "[prod] 제목", "description": "내용", "color": %d}]}
            """.formatted(color))));
    }

    @DisplayName("웹훅 URL이 비어 있으면 전송을 시도하지 않는다")
    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void skipWhenWebhookUrlIsBlank(String webhookUrl, CapturedOutput output) {
        // when
        notifier(webhookUrl).sendAsync(MESSAGE);

        // then
        assertThat(output.getAll()).doesNotContain("운영 알림 전송에 실패했습니다.");
        wireMock.verify(0, anyRequestedFor(anyUrl()));
    }

    @DisplayName("환경명을 붙인 제목은 256자, 본문은 4096자를 넘으면 말줄임표를 포함해 자른다")
    @Test
    void truncateToDiscordLimit() throws IOException {
        // when
        notifier().sendAsync(new OpsMessage(OpsLevel.INFO, "가".repeat(256), "나".repeat(4097)));

        // then
        JsonNode embed = sentEmbed();
        assertAll(
            () -> assertThat(embed.path("title").asText()).isEqualTo("[prod] " + "가".repeat(248) + "…"),
            () -> assertThat(embed.path("description").asText()).isEqualTo("나".repeat(4095) + "…")
        );
    }

    @DisplayName("길이 제한에 딱 맞는 제목과 본문은 자르지 않는다")
    @Test
    void keepTextAtDiscordLimit() throws IOException {
        // when
        notifier().sendAsync(new OpsMessage(OpsLevel.INFO, "가".repeat(249), "나".repeat(4096)));

        // then
        JsonNode embed = sentEmbed();
        assertAll(
            () -> assertThat(embed.path("title").asText()).isEqualTo("[prod] " + "가".repeat(249)),
            () -> assertThat(embed.path("description").asText()).isEqualTo("나".repeat(4096))
        );
    }

    @DisplayName("자르는 위치에 이모지가 걸리면 이모지를 통째로 제외한다")
    @Test
    void truncateWithoutSplittingEmoji() throws IOException {
        // when
        notifier().sendAsync(new OpsMessage(OpsLevel.INFO, "제목", "나".repeat(4094) + "😀😀"));

        // then
        assertThat(sentEmbed().path("description").asText()).isEqualTo("나".repeat(4094) + "…");
    }

    @DisplayName("디스코드가 실패로 응답해도 예외를 전파하지 않고 웹훅 URL 없이 로그를 남긴다")
    @ParameterizedTest
    @ValueSource(ints = {404, 429, 500})
    void doNotPropagateErrorResponse(int status, CapturedOutput output) {
        // given
        wireMock.stubFor(post(urlEqualTo(WEBHOOK_PATH)).willReturn(aResponse().withStatus(status)));

        // when & then
        assertThatCode(() -> notifier().sendAsync(MESSAGE)).doesNotThrowAnyException();
        assertFailureLoggedWithoutToken(output);
    }

    @DisplayName("응답이 제한 시간을 넘겨도 예외를 전파하지 않고 웹훅 URL 없이 로그를 남긴다")
    @Test
    void doNotPropagateTimeout(CapturedOutput output) {
        // given
        wireMock.stubFor(post(urlEqualTo(WEBHOOK_PATH)).willReturn(aResponse().withStatus(204).withFixedDelay(1_000)));

        // when & then
        assertThatCode(() -> notifier().sendAsync(MESSAGE)).doesNotThrowAnyException();
        assertFailureLoggedWithoutToken(output);
    }

    @DisplayName("웹훅 URL 형식이 잘못되어도 예외를 전파하지 않고 웹훅 URL 없이 로그를 남긴다")
    @Test
    void doNotPropagateInvalidUrl(CapturedOutput output) {
        // given
        OpsNotifier notifier = notifier("http://invalid host/test-webhook-token");

        // when & then
        assertThatCode(() -> notifier.sendAsync(MESSAGE)).doesNotThrowAnyException();
        assertFailureLoggedWithoutToken(output);
    }

    private void assertFailureLoggedWithoutToken(CapturedOutput output) {
        assertThat(output.getAll())
            .containsPattern("WARN .*운영 알림 전송에 실패했습니다\\.")
            .doesNotContain("test-webhook-token");
    }

    private JsonNode sentEmbed() throws IOException {
        byte[] body = wireMock.findAll(postRequestedFor(urlEqualTo(WEBHOOK_PATH))).getFirst().getBody();
        return new ObjectMapper().readTree(body).path("embeds").path(0);
    }

    private OpsNotifier notifier() {
        return notifier(wireMock.baseUrl() + WEBHOOK_PATH);
    }

    private OpsNotifier notifier(String webhookUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setReadTimeout(Duration.ofMillis(300));
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        return new DiscordOpsNotifier(RestClient.builder().requestFactory(requestFactory).build(),
            new DiscordProperties(webhookUrl), environment);
    }
}
