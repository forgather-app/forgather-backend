package com.forgather.domain.notification.service;

import org.springframework.http.HttpStatus;

import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

/**
 * 탈퇴하지 않은 호스트 전원에게 같은 내용의 알림을 만드는 요청.
 * 호출자가 {@link NotificationService#createForAllActiveHosts(NotificationBroadcastCommand)}에 직접 넘긴다.
 * 수신자를 담지 않고 SQL이 호스트를 고르므로, 재실행 시 중복을 막는 dedupeKeyPrefix가 필수다. 최종 키는 prefix + hostId다.
 *
 * @param type            알림 종류
 * @param targetType      알림 분류. 없으면 null
 * @param link            탭 시 이동할 주소. 없으면 null
 * @param dedupeKeyPrefix 중복 방지 키 접두어. 예: "BROADCAST:7:"
 * @param title           알림 제목. 템플릿을 거치지 않고 호출자가 정한 문구를 그대로 저장한다
 * @param body            알림 본문
 */
public record NotificationBroadcastCommand(
    NotificationType type,
    NotificationTargetType targetType,
    String link,
    String dedupeKeyPrefix,
    String title,
    String body
) {

    /**
     * dedupe_key 컬럼 길이(255)에서 호스트 id의 최대 자릿수(BIGINT 19자리)를 뺀 값.
     */
    public static final int MAX_DEDUPE_KEY_PREFIX_LENGTH = 236;

    /**
     * 제목·본문·링크는 여기서 검사하지 않는다. 저장 직전에 알림 저장 규칙({@code Notification.validateContent},
     * {@code Notification.validateLink})으로 검증한다.
     */
    public NotificationBroadcastCommand {
        if (type == null) {
            throw new BaseNullPointerException("알림 종류는 null일 수 없습니다.");
        }
        validateDedupeKeyPrefix(dedupeKeyPrefix);
    }

    private static void validateDedupeKeyPrefix(String dedupeKeyPrefix) {
        if (dedupeKeyPrefix == null) {
            throw new BaseNullPointerException("호스트 전원 알림의 중복 방지 키 접두어는 null일 수 없습니다.");
        }
        if (dedupeKeyPrefix.isBlank()) {
            throw new BaseException("호스트 전원 알림의 중복 방지 키 접두어는 공백만 입력할 수 없습니다.",
                HttpStatus.INTERNAL_SERVER_ERROR);
        }
        if (dedupeKeyPrefix.length() > MAX_DEDUPE_KEY_PREFIX_LENGTH) {
            throw new BaseException("호스트 전원 알림의 중복 방지 키 접두어는 최대 %d자까지 가능합니다. length: %d"
                .formatted(MAX_DEDUPE_KEY_PREFIX_LENGTH, dedupeKeyPrefix.length()), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
}
