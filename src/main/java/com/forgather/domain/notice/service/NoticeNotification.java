package com.forgather.domain.notice.service;

import com.forgather.domain.notice.model.Notice;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationBroadcastCommand;

/**
 * 관리자가 고른 공지를 탈퇴하지 않은 호스트 전원에게 알리는 요청을 만든다. 제목·본문은 관리자가 발송할 때 쓴 문구다.
 * 중복 방지 키는 NOTICE:{noticeId}:{hostId}이므로, 같은 공지를 다시 보내면 아직 받지 않은 호스트에게만 만들어진다.
 */
public final class NoticeNotification {

    private static final String DEDUPE_KEY_PREFIX_FORMAT = "NOTICE:%d:";

    private NoticeNotification() {
    }

    public static NotificationBroadcastCommand broadcastCommand(Notice notice, String title, String body) {
        return new NotificationBroadcastCommand(
            NotificationType.NOTICE_PUBLISHED,
            NotificationTarget.notice(notice.getId()),
            DEDUPE_KEY_PREFIX_FORMAT.formatted(notice.getId()),
            title,
            body
        );
    }
}
