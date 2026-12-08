package com.forgather.domain.notification.repository;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.model.Notification;
import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.domain.notification.model.NotificationType;

public interface NotificationRepository {

    Notification save(Notification notification);

    /**
     * dedupeKey UNIQUE 충돌을 서비스 트랜잭션 안에서 잡기 위해 즉시 flush한다.
     */
    Notification saveAndFlush(Notification notification);

    boolean existsByDedupeKey(String dedupeKey);

    /**
     * 호스트의 알림함 목록. 삭제된 알림은 제외한다. 정렬은 서비스가 createdAt·id 내림차순으로 고정해 넘긴다.
     * host_id 등치 조건과 created_at 정렬이라 IX_notification_host_id_created_at을 탄다.
     */
    Page<Notification> findAllByHostAndDeletedAtIsNull(Host host, Pageable pageable);

    long countByHostAndReadAtIsNullAndDeletedAtIsNull(Host host);

    /**
     * 호스트의 읽지 않은 알림을 모두 읽음 처리한다. 멱등이며 이미 읽은 행과 삭제된 행은 건드리지 않는다.
     * 호출 시점의 미읽음 전체가 대상이다.
     * 영속성 컨텍스트에 반영되지 않으므로, 같은 트랜잭션에서 대상 알림을 로드한 뒤 호출하거나 호출 뒤 다시 읽지 않는다.
     *
     * @return 갱신된 행 수
     */
    @Modifying(flushAutomatically = true)
    @Query("""
        UPDATE Notification n
        SET n.readAt = :now, n.updatedAt = :now
        WHERE n.host = :host
            AND n.readAt IS NULL
            AND n.deletedAt IS NULL
        """)
    int readAllByHost(@Param("host") Host host, @Param("now") LocalDateTime now);

    /**
     * 탈퇴하지 않은 호스트 전원에게 같은 내용의 알림 행을 한 문장으로 만든다. dedupe_key는 prefix + host.id다.
     * 대상 키(target_key)는 비워 두고 이동할 주소는 link에 넣는다.
     * 같은 키의 알림이 이미 있는 호스트는 NOT EXISTS로 건너뛴다. INSERT IGNORE는 FK 위반 같은 다른 오류까지 숨기므로 쓰지 않는다.
     * created_at·updated_at은 JPA가 쓰는 값과 시간대를 맞추기 위해 호출자가 넘긴다(MySQL NOW()는 세션 시간대 UTC).
     *
     * @return 생성한 행 수
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
        INSERT INTO notification
            (host_id, type, title, body, target_type, link, dedupe_key, created_at, updated_at)
        SELECT h.id, :type, :title, :body, :targetType, :link, CONCAT(:dedupeKeyPrefix, h.id), :now, :now
        FROM host h
        WHERE h.deleted_at IS NULL
            AND NOT EXISTS (
                SELECT 1
                FROM notification n
                WHERE n.dedupe_key = CONCAT(:dedupeKeyPrefix, h.id)
            )
        """, nativeQuery = true)
    int insertForAllActiveHosts(
        @Param("type") String type,
        @Param("title") String title,
        @Param("body") String body,
        @Param("targetType") String targetType,
        @Param("link") String link,
        @Param("dedupeKeyPrefix") String dedupeKeyPrefix,
        @Param("now") LocalDateTime now
    );

    /**
     * 같은 종류·대상을 가리키는 알림을 모두 soft delete한다. 대상(공지 등)이 삭제됐을 때 알림함에서 제외하기 위함이다.
     * 자식 엔티티가 없는 리프 엔티티의 벌크 soft delete이므로 updatedAt을 직접 세팅하고 clearAutomatically는 쓰지 않는다.
     * type 조건이 있어 IX_notification_type_target_created_at을 탄다.
     * 영속성 컨텍스트에 반영되지 않으므로, 같은 트랜잭션에서 대상 알림을 로드한 뒤 호출하거나 호출 뒤 다시 읽지 않는다.
     *
     * @return 삭제한 행 수
     */
    @Modifying(flushAutomatically = true)
    @Query("""
        UPDATE Notification n
        SET n.deletedAt = :now, n.updatedAt = :now
        WHERE n.type = :type
            AND n.targetType = :targetType
            AND n.targetKey = :targetKey
            AND n.deletedAt IS NULL
        """)
    int softDeleteAllByTypeAndTarget(
        @Param("type") NotificationType type,
        @Param("targetType") NotificationTargetType targetType,
        @Param("targetKey") String targetKey,
        @Param("now") LocalDateTime now
    );
}
