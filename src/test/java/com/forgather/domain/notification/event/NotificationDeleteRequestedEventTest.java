package com.forgather.domain.notification.event;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.global.exception.BaseNullPointerException;

class NotificationDeleteRequestedEventTest {

    @DisplayName("알림 종류가 null이면 알림 삭제 요청을 만들 수 없다")
    @Test
    void rejectNullType() {
        // when & then
        assertThatThrownBy(() -> new NotificationDeleteRequestedEvent(null, NotificationTarget.notice(7L)))
            .isInstanceOf(BaseNullPointerException.class)
            .hasMessageContaining("알림 종류는 null일 수 없습니다.");
    }

    @DisplayName("알림 대상이 null이면 알림 삭제 요청을 만들 수 없다")
    @Test
    void rejectNullTarget() {
        // when & then
        assertThatThrownBy(() -> new NotificationDeleteRequestedEvent(NotificationType.NOTICE_PUBLISHED, null))
            .isInstanceOf(BaseNullPointerException.class)
            .hasMessageContaining("알림 대상은 null일 수 없습니다.");
    }
}
