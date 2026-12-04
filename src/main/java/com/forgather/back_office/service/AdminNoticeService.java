package com.forgather.back_office.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.forgather.back_office.dto.AdminNoticeDetailResponse;
import com.forgather.back_office.dto.AdminNoticeNotificationResponse;
import com.forgather.back_office.dto.AdminNoticeResponse;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.dto.SendNoticeNotificationRequest;
import com.forgather.back_office.dto.UpdateNoticeRequest;
import com.forgather.domain.notice.model.Notice;
import com.forgather.domain.notice.repository.NoticeRepository;
import com.forgather.domain.notice.service.NoticeNotification;
import com.forgather.domain.notification.event.NotificationDeleteRequestedEvent;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminNoticeService {

    private final NoticeRepository noticeRepository;
    private final NotificationService notificationService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 공지를 등록한다. 등록만으로는 알림을 만들지 않는다.
     * 공지 알림은 관리자가 고른 공지에 대해서만 {@link #sendNotification(Long, SendNoticeNotificationRequest)}으로 수동으로 보낸다.
     */
    @Transactional
    public AdminNoticeDetailResponse create(RegisterNoticeRequest request) {
        Notice notice = noticeRepository.save(request.toEntity());
        return AdminNoticeDetailResponse.from(notice);
    }

    /**
     * 공지 제목·본문을 수정한다. 알림 발송과 같은 공지 행 잠금으로 시작해, 발송 중이면 발송이 커밋된 뒤 실행된다.
     * 잠그지 않고 읽으면 커밋 전의 발송 시각을 읽고, 모든 열을 UPDATE하면서 발송이 기록한 시각을 지운다.
     */
    @Transactional
    public AdminNoticeDetailResponse update(Long noticeId, UpdateNoticeRequest request) {
        Notice notice = noticeRepository.getByIdAndDeletedAtIsNullWithLockOrThrow(noticeId);
        String title = request.title() != null ? request.title() : notice.getTitle();
        String body = request.body() != null ? request.body() : notice.getBody();
        notice.update(title, body);
        return AdminNoticeDetailResponse.from(notice);
    }

    /**
     * 공지를 삭제하고, 커밋 뒤 이 공지를 가리키는 알림을 알림함에서 숨기도록 요청한다.
     * 알림을 보낸 적이 없는 공지라면 숨길 알림이 없어 아무 일도 일어나지 않는다.
     * 공지 수정은 알림을 만들지도 숨기지도 않는다.
     */
    @Transactional
    public void delete(Long noticeId) {
        Notice notice = noticeRepository.getByIdAndDeletedAtIsNullOrThrow(noticeId);
        notice.delete();
        eventPublisher.publishEvent(new NotificationDeleteRequestedEvent(
            NotificationType.NOTICE_PUBLISHED, NotificationTarget.notice(notice.getId())));
    }

    /**
     * 공지 알림을 탈퇴하지 않은 호스트 전원에게 만든다. 알림 생성과 발송 시각 기록을 한 트랜잭션에서 처리하므로,
     * 알림 생성이 실패하면 발송 시각도 남지 않고 예외가 관리자에게 그대로 전달된다.
     * 알림 제목·본문은 템플릿을 쓰지 않고 관리자가 요청에 쓴 문구를 그대로 저장한다.
     * 이미 받은 호스트는 건너뛰므로 재발송하면 그 사이 가입한 호스트에게만, 그때 쓴 문구로 만들어진다.
     * 새로 만든 알림이 없으면 발송 시각을 바꾸지 않는다.
     * <p>
     * 공지 행을 잠그고 시작해 같은 공지의 동시 발송을 직렬화한다. 뒤의 요청은 앞의 요청이 커밋된 뒤 실행되어
     * 이미 받은 호스트를 건너뛰고 0건으로 성공한다. 잠그지 않으면 REPEATABLE READ에서 두 INSERT … SELECT가 데드락으로 끝난다.
     * 발송 시각은 컬럼(TIMESTAMP)과 같은 초 단위로 잘라 응답과 이후 조회의 값을 맞춘다.
     */
    @Transactional
    public AdminNoticeNotificationResponse sendNotification(Long noticeId, SendNoticeNotificationRequest request) {
        Notice notice = noticeRepository.getByIdAndDeletedAtIsNullWithLockOrThrow(noticeId);
        int createdCount = notificationService.createForAllActiveHosts(
            NoticeNotification.broadcastCommand(notice, request.title(), request.body()));
        if (createdCount > 0) {
            notice.markNotificationSent(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        }
        return AdminNoticeNotificationResponse.of(notice, createdCount);
    }

    public AdminNoticeResponse getAllNotices(Pageable pageable) {
        return AdminNoticeResponse.from(noticeRepository.findAllByDeletedAtIsNull(pageable));
    }

    public AdminNoticeDetailResponse getNotice(Long noticeId) {
        return AdminNoticeDetailResponse.from(noticeRepository.getByIdAndDeletedAtIsNullOrThrow(noticeId));
    }
}
