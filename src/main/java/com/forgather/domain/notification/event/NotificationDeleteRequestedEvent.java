package com.forgather.domain.notification.event;

import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.global.exception.BaseNullPointerException;

/**
 * 같은 종류·대상을 가리키는 알림을 모두 숨기는 요청. 대상(공지 등)이 삭제될 때 기능 도메인이 자기 트랜잭션 안에서 발행한다.
 * 기능 트랜잭션이 커밋되면 {@link NotificationDeleteRequestedEventListener}가 별도 트랜잭션에서 알림을 soft delete하고,
 * 롤백되면 알림을 건드리지 않는다.
 *
 * @param type   숨길 알림의 종류
 * @param target 숨길 알림이 가리키는 대상
 */
public record NotificationDeleteRequestedEvent(
    NotificationType type,
    NotificationTarget target
) {

    public NotificationDeleteRequestedEvent {
        if (type == null) {
            throw new BaseNullPointerException("알림 종류는 null일 수 없습니다.");
        }
        if (target == null) {
            throw new BaseNullPointerException("알림 대상은 null일 수 없습니다.");
        }
    }
}
