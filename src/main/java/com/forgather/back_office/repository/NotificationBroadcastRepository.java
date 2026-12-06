package com.forgather.back_office.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import com.forgather.back_office.model.NotificationBroadcast;

public interface NotificationBroadcastRepository {

    NotificationBroadcast save(NotificationBroadcast broadcast);

    /**
     * 발송 이력 목록. 발송한 관리자 이름을 함께 보여주므로 관리자를 같이 읽는다.
     */
    @EntityGraph(attributePaths = "adminUser")
    Page<NotificationBroadcast> findAllByDeletedAtIsNull(Pageable pageable);
}
