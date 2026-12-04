package com.forgather.domain.notification.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

/**
 * 탈퇴하지 않은 호스트 전원에게 같은 내용의 알림을 만드는 요청.
 * 호출자가 {@link NotificationService#createForAllActiveHosts(NotificationBroadcastCommand)}에 직접 넘긴다.
 * 수신자를 담지 않고 SQL이 호스트를 고르므로, 재실행 시 중복을 막는 dedupeKeyPrefix가 필수다. 최종 키는 prefix + hostId다.
 *
 * @param type            알림 종류
 * @param target          탭 시 이동할 대상. 없으면 null
 * @param dedupeKeyPrefix 중복 방지 키 접두어. 예: "NOTICE:7:"
 * @param variables       템플릿 변수 이름과 값. 없으면 빈 Map
 */
public record NotificationBroadcastCommand(
    NotificationType type,
    NotificationTarget target,
    String dedupeKeyPrefix,
    Map<String, String> variables
) {

    /**
     * dedupe_key 컬럼 길이(255)에서 호스트 id의 최대 자릿수(BIGINT 19자리)를 뺀 값.
     */
    public static final int MAX_DEDUPE_KEY_PREFIX_LENGTH = 236;

    /**
     * 변수 값의 null은 여기서 검사하지 않고 렌더링 단계에서 거른다. 변수 검증 규칙을 템플릿 한 곳에 모으기 위해서다.
     */
    public NotificationBroadcastCommand {
        if (type == null) {
            throw new BaseNullPointerException("알림 종류는 null일 수 없습니다.");
        }
        validateDedupeKeyPrefix(dedupeKeyPrefix);
        variables = variables == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(variables));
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
