package com.forgather.domain.notification.repository;

import java.util.Optional;

import org.springframework.http.HttpStatus;

import com.forgather.domain.notification.model.NotificationTemplate;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

public interface NotificationTemplateRepository {

    Optional<NotificationTemplate> findByTypeAndDeletedAtIsNull(NotificationType type);

    /**
     * 종류의 템플릿을 조회한다. 모든 종류는 삭제되지 않은 템플릿 행을 가져야 하므로, 없으면 서버 구성 오류로 분류한다.
     */
    default NotificationTemplate getByTypeOrThrow(NotificationType type) {
        if (type == null) {
            throw new BaseNullPointerException("알림 종류는 null일 수 없습니다.");
        }
        return findByTypeAndDeletedAtIsNull(type)
            .orElseThrow(() -> new BaseException("알림 템플릿이 없습니다. type: " + type,
                HttpStatus.INTERNAL_SERVER_ERROR));
    }
}
