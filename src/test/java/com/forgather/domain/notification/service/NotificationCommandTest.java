package com.forgather.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.NotificationFixture;
import com.forgather.global.exception.BaseNullPointerException;

class NotificationCommandTest {

    @DisplayName("수신 호스트가 null이면 알림 생성 요청을 만들 수 없다")
    @Test
    void rejectNullRecipient() {
        // when & then
        assertThatThrownBy(() -> new NotificationCommand(
            null, NotificationType.GUEST_BOOK_CARD_WRITTEN, null, null, NotificationFixture.guestBookVariables()))
            .isInstanceOf(BaseNullPointerException.class)
            .hasMessageContaining("알림 수신 호스트는 null일 수 없습니다.");
    }

    @DisplayName("알림 종류가 null이면 알림 생성 요청을 만들 수 없다")
    @Test
    void rejectNullType() {
        // given
        Host host = HostFixture.createHost();

        // when & then
        assertThatThrownBy(
            () -> new NotificationCommand(host, null, null, null, NotificationFixture.guestBookVariables()))
            .isInstanceOf(BaseNullPointerException.class)
            .hasMessageContaining("알림 종류는 null일 수 없습니다.");
    }

    @DisplayName("템플릿 변수를 null로 넘기면 빈 Map으로 보관한다")
    @Test
    void defaultVariablesToEmptyMap() {
        // given
        Host host = HostFixture.createHost();

        // when
        NotificationCommand command =
            new NotificationCommand(host, NotificationType.GUEST_BOOK_CARD_WRITTEN, null, null, null);

        // then
        assertThat(command.variables()).isEmpty();
    }

    @DisplayName("템플릿 변수는 복사해 보관하므로 원본을 바꿔도 요청은 바뀌지 않고, 보관한 변수는 수정할 수 없다")
    @Test
    void copyVariables() {
        // given
        Host host = HostFixture.createHost();
        Map<String, String> variables = new HashMap<>(NotificationFixture.guestBookVariables());
        NotificationCommand command =
            new NotificationCommand(host, NotificationType.GUEST_BOOK_CARD_WRITTEN, null, null, variables);

        // when
        variables.put("message", "바뀐 메시지");

        // then
        assertAll(
            () -> assertThat(command.variables()).containsEntry("message", NotificationFixture.MESSAGE),
            () -> assertThatThrownBy(() -> command.variables().put("extra", "값"))
                .isInstanceOf(UnsupportedOperationException.class)
        );
    }

    /**
     * 요청은 기능 트랜잭션 안에서 만들어진다. 변수 값 오류는 커밋 뒤 렌더링 단계에서 실패해야 기능이 롤백되지 않는다.
     */
    @DisplayName("템플릿 변수 값이 null이어도 요청은 만들어지고 검증은 렌더링 단계로 미룬다")
    @Test
    void deferNullVariableValueToRendering() {
        // given
        Host host = HostFixture.createHost();
        Map<String, String> variables = new HashMap<>();
        variables.put("nickname", null);
        variables.put("message", NotificationFixture.MESSAGE);

        // when
        NotificationCommand command =
            new NotificationCommand(host, NotificationType.GUEST_BOOK_CARD_WRITTEN, null, null, variables);

        // then
        assertThat(command.variables()).containsEntry("nickname", null);
    }
}
