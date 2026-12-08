package com.forgather.fixture;

import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationBroadcastCommand;

public class NotificationBroadcastCommandFixture {

    public static final String NOTIFICATION_TITLE = "11월 정기 점검 안내";
    public static final String NOTIFICATION_BODY = "새벽 2시부터 4시까지 서비스를 이용할 수 없어요.";
    public static final String NOTIFICATION_LINK = "https://forgather.app/notices/7";

    public static String dedupeKeyPrefix(Long broadcastId) {
        return "BROADCAST:%d:".formatted(broadcastId);
    }

    public static NotificationBroadcastCommand createAdminCommand(Long broadcastId) {
        return createAdminCommand(broadcastId, NOTIFICATION_TITLE, NOTIFICATION_BODY);
    }

    public static NotificationBroadcastCommand createAdminCommand(Long broadcastId, String title, String body) {
        return new NotificationBroadcastCommand(
            NotificationType.ADMIN_MESSAGE,
            NotificationTargetType.NOTICE,
            NOTIFICATION_LINK,
            dedupeKeyPrefix(broadcastId),
            title,
            body
        );
    }

    public static NotificationBroadcastCommand createAdminCommandWithoutTargetTypeAndLink(Long broadcastId) {
        return new NotificationBroadcastCommand(
            NotificationType.ADMIN_MESSAGE,
            null,
            null,
            dedupeKeyPrefix(broadcastId),
            NOTIFICATION_TITLE,
            NOTIFICATION_BODY
        );
    }

    public static NotificationBroadcastCommand createAdminCommandWithLink(Long broadcastId, String link) {
        return new NotificationBroadcastCommand(
            NotificationType.ADMIN_MESSAGE,
            null,
            link,
            dedupeKeyPrefix(broadcastId),
            NOTIFICATION_TITLE,
            NOTIFICATION_BODY
        );
    }
}
