package com.forgather.back_office.service;

import java.util.Map;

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
import com.forgather.domain.notification.event.NotificationBroadcastRequestedEvent;
import com.forgather.domain.notification.event.NotificationDeleteRequestedEvent;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.service.NotificationBroadcastCommand;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminNoticeService {

    private final NoticeRepository noticeRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public AdminNoticeDetailResponse create(RegisterNoticeRequest request) {
        Notice notice = noticeRepository.save(request.toEntity());
        eventPublisher.publishEvent(new NotificationBroadcastRequestedEvent(new NotificationBroadcastCommand(
            NotificationType.NOTICE_PUBLISHED,
            NotificationTarget.notice(notice.getId()),
            noticeDedupeKeyPrefix(notice.getId()),
            Map.of("noticeTitle", notice.getTitle())
        )));
        return AdminNoticeDetailResponse.from(notice);
    }

    private String noticeDedupeKeyPrefix(Long noticeId) {
        return "NOTICE:%d:".formatted(noticeId);
    }

    @Transactional
    public AdminNoticeDetailResponse update(Long noticeId, UpdateNoticeRequest request) {
        Notice notice = noticeRepository.getByIdAndDeletedAtIsNullOrThrow(noticeId);
        String title = request.title() != null ? request.title() : notice.getTitle();
        String body = request.body() != null ? request.body() : notice.getBody();
        notice.update(title, body);
        return AdminNoticeDetailResponse.from(notice);
    }

    /**
     * 공지를 삭제하고, 커밋 뒤 이 공지를 가리키는 알림을 알림함에서 숨기도록 요청한다.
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
