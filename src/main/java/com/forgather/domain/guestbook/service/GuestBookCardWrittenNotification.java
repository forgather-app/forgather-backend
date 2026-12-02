package com.forgather.domain.guestbook.service;

import java.util.Map;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationCommand;

/**
 * 방명록 카드가 작성됐을 때 스페이스 호스트에게 보낼 알림 생성 요청을 만든다.
 */
public final class GuestBookCardWrittenNotification {

    private GuestBookCardWrittenNotification() {
    }

    public static NotificationCommand of(Host recipient, String spaceCode, String nickname) {
        return new NotificationCommand(
            recipient,
            NotificationType.GUEST_BOOK_CARD_WRITTEN,
            NotificationTarget.guestBook(spaceCode),
            null,
            Map.of("nickname", nickname)
        );
    }
}
