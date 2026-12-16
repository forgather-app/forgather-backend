package com.forgather.domain.guestbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationCommand;
import com.forgather.fixture.HostFixture;

class GuestBookCardWrittenNotificationTest {

    private final Host host = HostFixture.createHost();

    @DisplayName("방명록 작성 알림 요청은 스페이스 호스트를 수신자로, 스페이스 코드를 대상으로 하고 중복 방지 키가 없다")
    @Test
    void createCommand() {
        // when
        NotificationCommand command = GuestBookCardWrittenNotification.of(host, "spacecode1", "레오");

        // then
        assertAll(
            () -> assertThat(command.recipient()).isSameAs(host),
            () -> assertThat(command.type()).isEqualTo(NotificationType.GUEST_BOOK_CARD_WRITTEN),
            () -> assertThat(command.target()).isEqualTo(NotificationTarget.guestBook("spacecode1")),
            () -> assertThat(command.dedupeKey()).isNull()
        );
    }

    @DisplayName("방명록 작성 알림 요청의 변수는 작성자 닉네임뿐이다")
    @Test
    void containOnlyNickname() {
        // when
        NotificationCommand command = GuestBookCardWrittenNotification.of(host, "spacecode1", "레오");

        // then
        assertThat(command.variables()).containsExactly(Map.entry("nickname", "레오"));
    }
}
