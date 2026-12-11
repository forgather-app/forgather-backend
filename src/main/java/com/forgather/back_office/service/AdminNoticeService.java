package com.forgather.back_office.service;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.forgather.back_office.dto.AdminNoticeResponse;
import com.forgather.back_office.dto.AdminNoticeDetailResponse;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.dto.UpdateNoticeRequest;
import com.forgather.domain.notice.model.Notice;
import com.forgather.domain.notice.repository.NoticeRepository;
import com.forgather.domain.notification.event.NotificationDeleteRequestedEvent;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminNoticeService {

    private final NoticeRepository noticeRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 공지를 등록한다. 등록만으로는 알림을 만들지 않는다.
     * 공지를 알리려면 관리자가 알림 발송 화면에서 알림을 따로 보낸다({@link AdminNotificationService}).
     */
    @Transactional
    public AdminNoticeDetailResponse create(RegisterNoticeRequest request) {
        Notice notice = noticeRepository.save(request.toEntity());
        return AdminNoticeDetailResponse.from(notice);
    }

    @Transactional
    public AdminNoticeDetailResponse update(Long noticeId, UpdateNoticeRequest request) {
        Notice notice = noticeRepository.getByIdAndDeletedAtIsNullOrThrow(noticeId);
        String title = request.title() != null ? request.title() : notice.getTitle();
        String body = request.body() != null ? request.body() : notice.getBody();
        boolean isImportant = request.isImportant() != null ? request.isImportant() : notice.isImportant();
        notice.update(title, body, isImportant);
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

    public AdminNoticeResponse getAllNotices(Pageable pageable) {
        return AdminNoticeResponse.from(noticeRepository.findAllByDeletedAtIsNull(pageable));
    }

    public AdminNoticeDetailResponse getNotice(Long noticeId) {
        return AdminNoticeDetailResponse.from(noticeRepository.getByIdAndDeletedAtIsNullOrThrow(noticeId));
    }
}
