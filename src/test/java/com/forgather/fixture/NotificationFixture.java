package com.forgather.fixture;

import java.time.LocalDateTime;
import java.util.Map;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.model.Notification;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationCommand;

public class NotificationFixture {

    public static final String SPACE_CODE = "abcdefghij";
    public static final String NICKNAME = "레오";
    /**
     * V47 시드 템플릿 "{nickname}님이 방명록을 남겼어요"를 NICKNAME으로 렌더링한 결과.
     */
    public static final String GUEST_BOOK_TITLE = NICKNAME + "님이 방명록을 남겼어요";
    /**
     * V47 시드의 방명록 본문. 변수가 없는 고정 문구다.
     */
    public static final String GUEST_BOOK_BODY = "방명록에서 확인해 보세요";
    public static final String NOTICE_TITLE = "공지가 도착했어요.";
    public static final String NOTICE_BODY = "11월 정기 점검 안내";

    public static Notification createNotification() {
        return createNotificationWithHost(HostFixture.createHost());
    }

    public static Notification createNotificationWithHost(Host host) {
        return new Notification(
            host,
            NotificationType.GUEST_BOOK_CARD_WRITTEN,
            GUEST_BOOK_TITLE,
            GUEST_BOOK_BODY,
            NotificationTarget.guestBook(SPACE_CODE),
            null
        );
    }

    public static Notification createReadNotificationWithHost(Host host) {
        Notification notification = createNotificationWithHost(host);
        notification.read(LocalDateTime.now());
        return notification;
    }

    public static Notification createDeletedNotificationWithHost(Host host) {
        Notification notification = createNotificationWithHost(host);
        notification.delete();
        return notification;
    }

    public static Notification createNotificationWithDedupeKey(String dedupeKey) {
        return new Notification(
            HostFixture.createHost(),
            NotificationType.GUEST_BOOK_CARD_WRITTEN,
            GUEST_BOOK_TITLE,
            GUEST_BOOK_BODY,
            NotificationTarget.guestBook(SPACE_CODE),
            dedupeKey
        );
    }

    public static Notification createWithTitleAndBody(String title, String body) {
        return new Notification(HostFixture.createHost(), NotificationType.GUEST_BOOK_CARD_WRITTEN, title, body,
            null, null);
    }

    /**
     * 공지 등록으로 만들어진 알림. 저장된 호스트를 받아야 중복 방지 키 NOTICE:{noticeId}:{hostId}를 만들 수 있다.
     */
    public static Notification createNoticeNotificationWithHost(Host host, Long noticeId) {
        return new Notification(
            host,
            NotificationType.NOTICE_PUBLISHED,
            NOTICE_TITLE,
            NOTICE_BODY,
            NotificationTarget.notice(noticeId),
            "NOTICE:%d:%d".formatted(noticeId, host.getId())
        );
    }

    public static Map<String, String> guestBookVariables() {
        return Map.of("nickname", NICKNAME);
    }

    public static NotificationCommand createCommandWithHost(Host host) {
        return createCommandWithHostAndDedupeKey(host, null);
    }

    /**
     * 변수를 비워, 알림 생성이 렌더링 단계에서 실패하게 만든다.
     */
    public static NotificationCommand createInvalidTemplateCommandWithHost(Host host) {
        return new NotificationCommand(
            host,
            NotificationType.GUEST_BOOK_CARD_WRITTEN,
            NotificationTarget.guestBook(SPACE_CODE),
            null,
            Map.of()
        );
    }

    public static NotificationCommand createCommandWithHostAndDedupeKey(Host host, String dedupeKey) {
        return new NotificationCommand(
            host,
            NotificationType.GUEST_BOOK_CARD_WRITTEN,
            NotificationTarget.guestBook(SPACE_CODE),
            dedupeKey,
            guestBookVariables()
        );
    }
}
