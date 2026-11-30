package com.forgather.domain.notification.event;

import com.forgather.domain.notification.service.NotificationBroadcastCommand;
import com.forgather.global.exception.BaseNullPointerException;

/**
 * 탈퇴하지 않은 호스트 전원에게 알림을 만드는 요청. 기능 도메인이 자기 트랜잭션 안에서 발행한다.
 * 기능 트랜잭션이 커밋되면 {@link NotificationBroadcastRequestedEventListener}가 별도 트랜잭션에서 알림을 만들고,
 * 롤백되면 만들지 않는다.
 *
 * @param command 호스트 전원 알림 생성 요청 내용
 */
public record NotificationBroadcastRequestedEvent(
    NotificationBroadcastCommand command
) {

    public NotificationBroadcastRequestedEvent {
        if (command == null) {
            throw new BaseNullPointerException("호스트 전원 알림 생성 요청은 null일 수 없습니다.");
        }
    }
}
