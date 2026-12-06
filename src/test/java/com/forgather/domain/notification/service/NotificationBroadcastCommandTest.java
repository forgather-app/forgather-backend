package com.forgather.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.fixture.NotificationBroadcastCommandFixture;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

class NotificationBroadcastCommandTest {

    private static final String TITLE = "알림 제목";
    private static final String BODY = "알림 본문";

    private NotificationBroadcastCommand createWithPrefix(String dedupeKeyPrefix) {
        return new NotificationBroadcastCommand(
            NotificationType.ADMIN_MESSAGE, NotificationTargetType.NOTICE,
            NotificationBroadcastCommandFixture.NOTIFICATION_LINK, dedupeKeyPrefix, TITLE, BODY);
    }

    @DisplayName("호스트 전원 알림 요청은 종류·분류·링크·중복 방지 키 접두어·제목·본문을 보관한다")
    @Test
    void createAdminCommand() {
        // when
        NotificationBroadcastCommand command = NotificationBroadcastCommandFixture.createAdminCommand(7L);

        // then
        assertAll(
            () -> assertThat(command.type()).isEqualTo(NotificationType.ADMIN_MESSAGE),
            () -> assertThat(command.targetType()).isEqualTo(NotificationTargetType.NOTICE),
            () -> assertThat(command.link()).isEqualTo(NotificationBroadcastCommandFixture.NOTIFICATION_LINK),
            () -> assertThat(command.dedupeKeyPrefix()).isEqualTo("BROADCAST:7:"),
            () -> assertThat(command.title()).isEqualTo(NotificationBroadcastCommandFixture.NOTIFICATION_TITLE),
            () -> assertThat(command.body()).isEqualTo(NotificationBroadcastCommandFixture.NOTIFICATION_BODY)
        );
    }

    @DisplayName("알림 종류가 null이면 요청을 만들 수 없다")
    @Test
    void rejectNullType() {
        // when & then
        assertThatThrownBy(() -> new NotificationBroadcastCommand(null, null, null, "BROADCAST:7:", TITLE, BODY))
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

    @DisplayName("분류와 링크 없이 요청을 만들 수 있다")
    @Test
    void allowNullTargetTypeAndLink() {
        // when
        NotificationBroadcastCommand command =
            new NotificationBroadcastCommand(NotificationType.ADMIN_MESSAGE, null, null, "BROADCAST:7:", TITLE, BODY);

        // then
        assertAll(
            () -> assertThat(command.targetType()).isNull(),
            () -> assertThat(command.link()).isNull()
        );
    }
}
