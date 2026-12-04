package com.forgather.fixture;

import java.util.Map;

import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationBroadcastCommand;

public class NotificationBroadcastCommandFixture {

    public static final String NOTICE_TITLE = "11월 정기 점검 안내";

    public static String noticeDedupeKeyPrefix(Long noticeId) {
        return "NOTICE:%d:".formatted(noticeId);
    }

    public static NotificationBroadcastCommand createNoticeCommand(Long noticeId) {
        return createNoticeCommand(noticeId, NOTICE_TITLE);
    }

    public static NotificationBroadcastCommand createNoticeCommand(Long noticeId, String noticeTitle) {
        return new NotificationBroadcastCommand(
            NotificationType.NOTICE_PUBLISHED,
            NotificationTarget.notice(noticeId),
            noticeDedupeKeyPrefix(noticeId),
            Map.of("noticeTitle", noticeTitle)
        );
    }

    public static NotificationBroadcastCommand createNoticeCommandWithoutTarget(Long noticeId) {
        return new NotificationBroadcastCommand(
            NotificationType.NOTICE_PUBLISHED,
            null,
            noticeDedupeKeyPrefix(noticeId),
            Map.of("noticeTitle", NOTICE_TITLE)
        );
    }

    /**
     * 변수를 비워, 알림 생성이 렌더링 단계에서 실패하게 만든다.
     */
    public static NotificationBroadcastCommand createInvalidTemplateCommand(Long noticeId) {
        return new NotificationBroadcastCommand(
            NotificationType.NOTICE_PUBLISHED,
            NotificationTarget.notice(noticeId),
            noticeDedupeKeyPrefix(noticeId),
            Map.of()
        );
    }
}
