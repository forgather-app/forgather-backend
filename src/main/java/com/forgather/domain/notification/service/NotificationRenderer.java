package com.forgather.domain.notification.service;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.forgather.domain.notification.model.NotificationContent;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.repository.NotificationTemplateRepository;

import lombok.RequiredArgsConstructor;

/**
 * 알림 종류의 템플릿을 notification_template에서 읽어 렌더링한다. 호출자의 트랜잭션에 참여한다.
 * <p>
 * 지금은 생성할 때마다 템플릿을 조회한다. 어드민 템플릿 수정과 함께 후속 이슈에서
 * 로컬 캐시(주기 갱신 + 저장 커밋 뒤 갱신)를 이 클래스 안에 둔다.
 */
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Service
public class NotificationRenderer {

    private final NotificationTemplateRepository notificationTemplateRepository;

    public NotificationContent render(NotificationType type, Map<String, String> variables) {
        return notificationTemplateRepository.getByTypeOrThrow(type).render(variables);
    }
}
