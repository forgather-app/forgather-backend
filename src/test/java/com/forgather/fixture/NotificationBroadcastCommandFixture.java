package com.forgather.fixture;

import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationBroadcastCommand;

public class NotificationBroadcastCommandFixture {

    public static final String NOTIFICATION_TITLE = "11월 정기 점검 안내";
    public static final String NOTIFICATION_BODY = "새벽 2시부터 4시까지 서비스를 이용할 수 없어요.";

    public static String noticeDedupeKeyPrefix(Long noticeId) {
        return "NOTICE:%d:".formatted(noticeId);
    }

    public static NotificationBroadcastCommand createNoticeCommand(Long noticeId) {
        return createNoticeCommand(noticeId, NOTIFICATION_TITLE, NOTIFICATION_BODY);
    }

    public static NotificationBroadcastCommand createNoticeCommand(Long noticeId, String title, String body) {
        return new NotificationBroadcastCommand(
            NotificationType.NOTICE_PUBLISHED,
            NotificationTarget.notice(noticeId),
            noticeDedupeKeyPrefix(noticeId),
            title,
            body
        );
    }

    public static NotificationBroadcastCommand createNoticeCommandWithoutTarget(Long noticeId) {
        return new NotificationBroadcastCommand(
            NotificationType.NOTICE_PUBLISHED,
            null,
            noticeDedupeKeyPrefix(noticeId),
            NOTIFICATION_TITLE,
            NOTIFICATION_BODY
        );
    }
}
