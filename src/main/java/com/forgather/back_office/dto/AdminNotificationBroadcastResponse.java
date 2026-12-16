package com.forgather.back_office.dto;

import java.time.LocalDateTime;

import com.forgather.back_office.model.NotificationBroadcast;
import com.forgather.domain.notification.model.NotificationTargetType;

/**
 * 관리자 알림 발송 1건. 발송 응답과 발송 이력 목록의 항목으로 쓴다.
 *
 * @param createdCount 이 발송으로 만들어진 알림 수
 * @param adminName    발송한 관리자의 로그인 이름
 */
public record AdminNotificationBroadcastResponse(
    Long id,
    String title,
    String body,
    NotificationTargetType targetType,
    String link,
    int createdCount,
    String adminName,
    LocalDateTime createdAt
) {

    public static AdminNotificationBroadcastResponse from(NotificationBroadcast broadcast) {
        return new AdminNotificationBroadcastResponse(
            broadcast.getId(),
            broadcast.getTitle(),
            broadcast.getBody(),
            broadcast.getTargetType(),
            broadcast.getLink(),
            broadcast.getCreatedCount(),
            broadcast.getAdminUser().getUsername(),
            broadcast.getCreatedAt()
        );
    }
}
