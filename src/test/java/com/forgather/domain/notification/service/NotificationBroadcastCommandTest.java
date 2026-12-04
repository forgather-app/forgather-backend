package com.forgather.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.fixture.NotificationBroadcastCommandFixture;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

class NotificationBroadcastCommandTest {

    private static final Map<String, String> VARIABLES = Map.of("noticeTitle", "공지");

    private NotificationBroadcastCommand createWithPrefix(String dedupeKeyPrefix) {
        return new NotificationBroadcastCommand(
            NotificationType.NOTICE_PUBLISHED, NotificationTarget.notice(7L), dedupeKeyPrefix, VARIABLES);
    }

    @DisplayName("공지 등록 알림 요청은 종류·대상·중복 방지 키 접두어·변수를 보관한다")
    @Test
    void createNoticeCommand() {
        // when
        NotificationBroadcastCommand command = NotificationBroadcastCommandFixture.createNoticeCommand(7L);

        // then
        assertAll(
            () -> assertThat(command.type()).isEqualTo(NotificationType.NOTICE_PUBLISHED),
            () -> assertThat(command.target()).isEqualTo(NotificationTarget.notice(7L)),
            () -> assertThat(command.dedupeKeyPrefix()).isEqualTo("NOTICE:7:"),
            () -> assertThat(command.variables())
                .containsExactlyEntriesOf(Map.of("noticeTitle", NotificationBroadcastCommandFixture.NOTICE_TITLE))
        );
    }

    @DisplayName("알림 종류가 null이면 요청을 만들 수 없다")
    @Test
    void rejectNullType() {
        // when & then
        assertThatThrownBy(() -> new NotificationBroadcastCommand(null, null, "NOTICE:7:", VARIABLES))
            .isInstanceOf(BaseNullPointerException.class)
            .hasMessageContaining("알림 종류는 null일 수 없습니다.");
    }

    @DisplayName("중복 방지 키 접두어가 null이면 요청을 만들 수 없다")
    @Test
    void rejectNullDedupeKeyPrefix() {
        // when & then
        assertThatThrownBy(() -> createWithPrefix(null))
            .isInstanceOf(BaseNullPointerException.class)
            .hasMessageContaining("중복 방지 키 접두어는 null일 수 없습니다.");
    }

    @DisplayName("중복 방지 키 접두어가 공백만이면 서버 오류로 분류한 예외를 던진다")
    @Test
    void rejectBlankDedupeKeyPrefix() {
        // when & then
        assertThatThrownBy(() -> createWithPrefix("   "))
            .isInstanceOfSatisfying(BaseException.class, exception ->
                assertThat(exception.getStatusCode()).isEqualTo(500))
            .hasMessageContaining("중복 방지 키 접두어는 공백만 입력할 수 없습니다.");
    }

    @DisplayName("중복 방지 키 접두어는 호스트 id 자리를 남긴 236자까지 허용한다")
    @Test
    void allowDedupeKeyPrefixAtMaxLength() {
        // given
        String prefix = "a".repeat(NotificationBroadcastCommand.MAX_DEDUPE_KEY_PREFIX_LENGTH);

        // when & then
        assertThatCode(() -> createWithPrefix(prefix)).doesNotThrowAnyException();
    }

    @DisplayName("중복 방지 키 접두어가 236자를 넘으면 예외를 던진다")
    @Test
    void rejectDedupeKeyPrefixOverMaxLength() {
        // given
        String prefix = "a".repeat(NotificationBroadcastCommand.MAX_DEDUPE_KEY_PREFIX_LENGTH + 1);

        // when & then
        assertThatThrownBy(() -> createWithPrefix(prefix))
            .isInstanceOf(BaseException.class)
            .hasMessageContaining("최대 236자까지 가능합니다.");
    }

    @DisplayName("대상 없이 요청을 만들 수 있고 변수를 null로 넘기면 빈 Map으로 보관한다")
    @Test
    void allowNullTargetAndDefaultVariables() {
        // when
        NotificationBroadcastCommand command =
            new NotificationBroadcastCommand(NotificationType.NOTICE_PUBLISHED, null, "NOTICE:7:", null);

        // then
        assertAll(
            () -> assertThat(command.target()).isNull(),
            () -> assertThat(command.variables()).isEmpty()
        );
    }
}
