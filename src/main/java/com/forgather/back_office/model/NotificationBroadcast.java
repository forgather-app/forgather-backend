package com.forgather.back_office.model;

import org.springframework.http.HttpStatus;

import com.forgather.domain.model.SoftDeleteEntity;
import com.forgather.domain.notification.model.Notification;
import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 관리자가 백오피스에서 호스트 전원에게 알림을 보낸 이력. 발송 1건이 1행이다.
 * id는 이 발송으로 만든 알림의 중복 방지 키(BROADCAST:{id}:{hostId})에 쓰여, 같은 발송이 한 호스트에게 두 번 만들어지지 않게 한다.
 * 제목·본문·링크는 알림과 같은 저장 규칙으로 검증한다.
 */
@Getter
@Entity
@Table(name = "notification_broadcast")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationBroadcast extends SoftDeleteEntity {

    private static final int TITLE_COLUMN_LENGTH = 1000;
    private static final int BODY_COLUMN_LENGTH = 5000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "admin_user_id", nullable = false)
    private AdminUser adminUser;

    @Column(name = "title", nullable = false, length = TITLE_COLUMN_LENGTH)
    private String title;

    @Column(name = "body", nullable = false, length = BODY_COLUMN_LENGTH)
    private String body;

    /**
     * 알림 분류. 고르지 않았으면 null이다.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", length = 30)
    private NotificationTargetType targetType;

    /**
     * 알림을 눌렀을 때 이동할 주소. 없으면 null이다.
     */
    @Column(name = "link", length = Notification.MAX_LINK_LENGTH)
    private String link;

    /**
     * 이 발송으로 만들어진 알림 수. 알림을 만든 뒤 기록한다.
     */
    @Column(name = "created_count", nullable = false)
    private int createdCount;

    public NotificationBroadcast(
        AdminUser adminUser,
        String title,
        String body,
        NotificationTargetType targetType,
        String link
    ) {
        if (adminUser == null) {
            throw new BaseNullPointerException("알림을 발송한 관리자는 null일 수 없습니다.");
        }
        Notification.validateContent(title, body);
        Notification.validateLink(link);
        this.adminUser = adminUser;
        this.title = title;
        this.body = body;
        this.targetType = targetType;
        this.link = link;
    }

    public void recordCreatedCount(int createdCount) {
        if (createdCount < 0) {
            throw new BaseException("발송 건수는 음수일 수 없습니다. createdCount: " + createdCount,
                HttpStatus.INTERNAL_SERVER_ERROR);
        }
        this.createdCount = createdCount;
    }
}
