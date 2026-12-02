package com.forgather.domain.guestbook.service;

import java.util.Map;

import com.forgather.domain.guestbook.model.GuestBookCard;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationCommand;
import com.forgather.domain.space.model.Space;

/**
 * 방명록 카드가 작성됐을 때 스페이스 호스트에게 보낼 알림 생성 요청을 만든다.
 */
public final class GuestBookCardWrittenNotification {

    /**
     * 사진만 남겨 메시지가 비어 있을 때의 본문. 알림 본문은 공백일 수 없다.
     */
    static final String EMPTY_MESSAGE_BODY = "사진을 남겼어요";

    private GuestBookCardWrittenNotification() {
    }

    public static NotificationCommand of(Host recipient, Space space, GuestBookCard card) {
        return new NotificationCommand(
            recipient,
            NotificationType.GUEST_BOOK_CARD_WRITTEN,
            NotificationTarget.guestBook(space.getCode()),
            null,
            Map.of(
                "nickname", card.getNickname(),
                "message", bodyOf(card.getMessage())
            )
        );
    }

    /**
     * 메시지는 자르지 않고 전체를 본문으로 쓴다. 카드 메시지 상한(500자)이 알림 본문 상한(500자)과 같다.
     * 미리보기 길이를 서버가 정하기로 결정되면 여기서 자른다.
     */
    private static String bodyOf(String message) {
        if (message.isBlank()) {
            return EMPTY_MESSAGE_BODY;
        }
        return message;
    }
}
