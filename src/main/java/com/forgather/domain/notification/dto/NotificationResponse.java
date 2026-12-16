package com.forgather.domain.notification.dto;

import java.time.LocalDateTime;

import com.forgather.domain.notification.model.Notification;
import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.domain.notification.model.NotificationType;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 알림함 목록 항목. targetType·targetKey·link·readAt은 null일 수 있다.
 * 지연 로딩을 피하기 위해 host는 읽지 않는다.
 */
public record NotificationResponse(

    @Schema(description = "알림 ID", example = "1")
    Long id,

    @Schema(description = "알림 종류. GUEST_BOOK_CARD_WRITTEN: 방명록 작성, NOTICE_PUBLISHED: 공지 등록, "
        + "ADMIN_MESSAGE: 운영자가 직접 보낸 알림. "
        + "값이 추가될 수 있으므로 모르는 값은 제목·본문만 표시한다")
    NotificationType type,

    @Schema(description = "알림 제목. 생성 시점에 렌더링해 저장한 문자열이며 최대 100자", example = "레오님이 방명록을 남겼어요")
    String title,

    @Schema(description = "알림 본문. 생성 시점에 렌더링해 저장한 문자열이며 최대 500자", example = "전시 잘봤다~~ 너가 최고야 🤙")
    String body,

    @Schema(
        description = "알림 분류. GUEST_BOOK: 방명록, NOTICE: 공지, SPACE: 스페이스, EXTERNAL: 서비스 밖의 페이지. "
            + "분류가 없으면 null. 값이 추가될 수 있다",
        example = "GUEST_BOOK",
        nullable = true)
    NotificationTargetType targetType,

    @Schema(
        description = "분류 대상의 키. targetType이 GUEST_BOOK이면 스페이스 코드. 운영자가 직접 보낸 알림은 null",
        example = "1234567890",
        nullable = true)
    String targetKey,

    @Schema(
        description = "알림을 눌렀을 때 이동할 주소. https://로 시작하는 URL이며 서비스 안의 화면도 전체 주소로 내려간다. "
            + "이동할 곳이 없으면 null",
        example = "https://forgather.app/notices/7",
        nullable = true)
    String link,
    @Schema(description = "읽음 처리 시각. 읽지 않았으면 null", example = "2026-11-01T16:05:00", nullable = true)
    LocalDateTime readAt,

    @Schema(description = "알림 생성 시각", example = "2026-11-01T16:00:00")
    LocalDateTime createdAt
) {

    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
            notification.getId(),
            notification.getType(),
            notification.getTitle(),
            notification.getBody(),
            notification.getTargetType(),
            notification.getTargetKey(),
            notification.getLink(),
            notification.getReadAt(),
            notification.getCreatedAt()
        );
    }
}
