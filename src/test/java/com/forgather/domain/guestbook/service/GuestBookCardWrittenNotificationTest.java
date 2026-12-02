package com.forgather.domain.guestbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.forgather.domain.guestbook.model.GuestBookCard;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationCommand;
import com.forgather.domain.space.model.Space;
import com.forgather.fixture.GuestBookCardFixture;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.SpaceFixture;

class GuestBookCardWrittenNotificationTest {

    private final Host host = HostFixture.createHost();
    private final Space space = SpaceFixture.createSpaceWithCode("spacecode1");

    @DisplayName("방명록 작성 알림 요청은 스페이스 호스트를 수신자로, 스페이스 코드를 대상으로 하고 중복 방지 키가 없다")
    @Test
    void createCommand() {
        // given
        GuestBookCard card = GuestBookCardFixture.createGuestBookCard(space, "레오", "전시 잘 봤어요");

        // when
        NotificationCommand command = GuestBookCardWrittenNotification.of(host, space, card);

        // then
        assertAll(
            () -> assertThat(command.recipient()).isSameAs(host),
            () -> assertThat(command.type()).isEqualTo(NotificationType.GUEST_BOOK_CARD_WRITTEN),
            () -> assertThat(command.target()).isEqualTo(NotificationTarget.guestBook("spacecode1")),
            () -> assertThat(command.dedupeKey()).isNull(),
            () -> assertThat(command.variables().keySet())
                .isEqualTo(NotificationType.GUEST_BOOK_CARD_WRITTEN.variables()),
            () -> assertThat(command.variables())
                .containsEntry("nickname", "레오")
                .containsEntry("message", "전시 잘 봤어요")
        );
    }

    @DisplayName("메시지는 자르지 않고 500자 전체와 줄바꿈을 그대로 본문 변수에 담는다")
    @Test
    void keepWholeMessage() {
        // given
        String message = "첫 줄\n" + "가".repeat(496);
        GuestBookCard card = GuestBookCardFixture.createGuestBookCard(space, "레오", message);

        // when
        NotificationCommand command = GuestBookCardWrittenNotification.of(host, space, card);

        // then
        assertThat(command.variables()).containsEntry("message", message);
    }

    @DisplayName("사진만 남겨 메시지가 비어 있으면 본문 변수에 대체 문구를 담는다")
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\n"})
    void replaceBlankMessage(String message) {
        // given
        GuestBookCard card = GuestBookCardFixture.createGuestBookCard(space, "레오", message);

        // when
        NotificationCommand command = GuestBookCardWrittenNotification.of(host, space, card);

        // then
        assertThat(command.variables())
            .containsEntry("message", GuestBookCardWrittenNotification.EMPTY_MESSAGE_BODY);
    }
}
