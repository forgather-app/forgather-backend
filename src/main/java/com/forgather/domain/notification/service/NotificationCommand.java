package com.forgather.domain.notification.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.global.exception.BaseNullPointerException;

/**
 * 알림 한 건의 생성 요청. 기능 도메인이 {@link com.forgather.domain.notification.event.NotificationRequestedEvent}에 담아 발행한다.
 *
 * @param recipient 수신 호스트
 * @param type      알림 종류 (템플릿 변수 이름을 선언한다)
 * @param target    탭 시 이동할 대상. 없으면 null
 * @param dedupeKey 스케줄 생성 알림의 중복 실행 방지 키. 이벤트 기반 알림은 null
 * @param variables 템플릿 변수 이름과 값. 없으면 빈 Map
 */
public record NotificationCommand(
    Host recipient,
    NotificationType type,
    NotificationTarget target,
    String dedupeKey,
    Map<String, String> variables
) {

    /**
     * 변수 값의 null은 여기서 거르지 않는다. 이 요청은 기능 트랜잭션 안에서 만들어지므로,
     * 렌더링 단계(커밋 뒤 리스너의 트랜잭션)에서 실패해야 알림 오류가 기능을 롤백시키지 않는다.
     */
    public NotificationCommand {
        if (recipient == null) {
            throw new BaseNullPointerException("알림 수신 호스트는 null일 수 없습니다.");
        }
        if (type == null) {
            throw new BaseNullPointerException("알림 종류는 null일 수 없습니다.");
        }
        variables = variables == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(variables));
    }
}
