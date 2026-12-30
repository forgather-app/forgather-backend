package com.forgather.global.external.discord;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.web.client.RestClient;

import com.forgather.global.config.AsyncConfig;
import com.forgather.global.external.discord.config.DiscordProperties;
import com.forgather.global.ops.OpsLevel;
import com.forgather.global.ops.OpsMessage;
import com.forgather.global.ops.OpsNotifier;

@SpringJUnitConfig
class DiscordOpsNotifierAsyncTest {

    @Autowired
    private OpsNotifier opsNotifier;

    @Autowired
    private CompletableFuture<String> sendingThreadName;

    @DisplayName("전송은 호출 스레드가 아니라 taskExecutor 스레드에서 실행한다")
    @Test
    void sendOnTaskExecutor() throws Exception {
        // when
        opsNotifier.sendAsync(new OpsMessage(OpsLevel.INFO, "제목", "내용"));

        // then
        assertThat(sendingThreadName.get(5, TimeUnit.SECONDS)).startsWith("async-task-");
    }

    @Configuration
    @Import({AsyncConfig.class, DiscordOpsNotifier.class})
    static class TestConfig {

        @Bean
        CompletableFuture<String> sendingThreadName() {
            return new CompletableFuture<>();
        }

        @Bean
        RestClient restClient(CompletableFuture<String> sendingThreadName) {
            return RestClient.builder()
                .requestInterceptor((request, body, execution) -> {
                    sendingThreadName.complete(Thread.currentThread().getName());
                    return new MockClientHttpResponse(new byte[0], HttpStatus.NO_CONTENT);
                })
                .build();
        }

        @Bean
        DiscordProperties discordProperties() {
            return new DiscordProperties("http://localhost/webhook");
        }
    }
}
