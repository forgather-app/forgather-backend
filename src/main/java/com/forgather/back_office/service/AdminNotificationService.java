package com.forgather.back_office.service;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.forgather.back_office.dto.AdminNotificationBroadcastResponse;
import com.forgather.back_office.dto.AdminNotificationBroadcastsResponse;
import com.forgather.back_office.dto.SendNotificationRequest;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.model.NotificationBroadcast;
import com.forgather.back_office.repository.NotificationBroadcastRepository;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationBroadcastCommand;
import com.forgather.domain.notification.service.NotificationService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminNotificationService {

    private static final String DEDUPE_KEY_PREFIX_FORMAT = "BROADCAST:%d:";

    private final NotificationBroadcastRepository notificationBroadcastRepository;
    private final NotificationService notificationService;

    /**
     * 관리자가 쓴 제목·본문·분류·링크로 탈퇴하지 않은 호스트 전원에게 알림을 만든다.
     * 발송 이력 저장과 알림 생성을 한 트랜잭션에서 처리하므로, 알림 생성이 실패하면 이력도 남지 않고 예외가 관리자에게 그대로 전달된다.
     * 중복 방지 키는 이력 id로 만든다(BROADCAST:{id}:{hostId}). 발송마다 id가 다르므로 보낼 때마다 호스트 전원이 새 알림을 받는다.
     * 같은 내용을 두 번 요청하면 두 번 나간다. 중복 요청은 화면의 확인 절차로 막는다.
     */
    @Transactional
    public AdminNotificationBroadcastResponse send(SendNotificationRequest request, AdminUser adminUser) {
        NotificationBroadcast broadcast = notificationBroadcastRepository.save(new NotificationBroadcast(
            adminUser, request.title(), request.body(), request.targetType(), request.link()));
        int createdCount = notificationService.createForAllActiveHosts(new NotificationBroadcastCommand(
            NotificationType.ADMIN_MESSAGE,
            request.targetType(),
            request.link(),
            DEDUPE_KEY_PREFIX_FORMAT.formatted(broadcast.getId()),
            request.title(),
            request.body()
        ));
        broadcast.recordCreatedCount(createdCount);
        return AdminNotificationBroadcastResponse.from(broadcast);
    }

    public AdminNotificationBroadcastsResponse getBroadcasts(Pageable pageable) {
        return AdminNotificationBroadcastsResponse.from(
            notificationBroadcastRepository.findAllByDeletedAtIsNull(pageable));
    }
}
