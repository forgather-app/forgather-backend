package com.forgather.back_office.dto;

import java.time.LocalDateTime;

import com.forgather.domain.notice.model.Notice;

/**
 * 공지 알림 발송 결과.
 *
 * @param noticeId           알림을 보낸 공지 id
 * @param createdCount       이번 발송으로 새로 만든 알림 수. 이미 받은 호스트는 건너뛰므로 재발송이면 0일 수 있다
 * @param notificationSentAt 마지막으로 알림이 1건 이상 만들어진 시각. 한 번도 만들어지지 않았으면 null
 */
public record AdminNoticeNotificationResponse(
    Long noticeId,
    int createdCount,
    LocalDateTime notificationSentAt
) {

    public static AdminNoticeNotificationResponse of(Notice notice, int createdCount) {
        return new AdminNoticeNotificationResponse(notice.getId(), createdCount, notice.getNotificationSentAt());
    }
}
