package com.forgather.domain.notification.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NotificationTypeTest {

    @DisplayName("방명록 작성 알림은 닉네임과 메시지 변수를 선언 순서대로 가진다")
    @Test
    void guestBookCardWrittenDeclaresVariables() {
        // when
        Set<String> variables = NotificationType.GUEST_BOOK_CARD_WRITTEN.variables();

        // then
        assertThat(variables).containsExactly("nickname", "message");
    }

    @DisplayName("공지 등록 알림은 공지 제목 변수를 가진다")
    @Test
    void noticePublishedDeclaresVariables() {
        // when
        Set<String> variables = NotificationType.NOTICE_PUBLISHED.variables();

        // then
        assertThat(variables).containsExactly("noticeTitle");
    }

    @DisplayName("선언된 변수 집합은 수정할 수 없다")
    @Test
    void variablesAreUnmodifiable() {
        // given
        Set<String> variables = NotificationType.GUEST_BOOK_CARD_WRITTEN.variables();

        // when & then
        assertThatThrownBy(() -> variables.add("extra"))
            .isInstanceOf(UnsupportedOperationException.class);
    }
}
