package com.forgather.domain.notice.model;

import java.time.LocalDateTime;

import com.forgather.domain.model.SoftDeleteEntity;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;
import com.forgather.global.util.TextLengthCounter;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notice extends SoftDeleteEntity {

    private static final int MAX_TITLE_LENGTH = 100;
    private static final int MAX_BODY_LENGTH = 10000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 1000)
    private String title;

    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String body;

    /**
     * 관리자가 이 공지의 알림을 마지막으로 보내 알림이 1건 이상 만들어진 시각. 보낸 적이 없으면 null이다.
     */
    private LocalDateTime notificationSentAt;

    public Notice(String title, String body) {
        validateText(title, "공지 제목", MAX_TITLE_LENGTH);
        validateText(body, "공지 본문", MAX_BODY_LENGTH);
        this.title = title;
        this.body = body;
    }

    public void update(String title, String body) {
        validateText(title, "공지 제목", MAX_TITLE_LENGTH);
        validateText(body, "공지 본문", MAX_BODY_LENGTH);
        this.title = title;
        this.body = body;
    }

    /**
     * 알림 발송 시각을 기록한다. 재발송으로 알림이 새로 만들어지면 그 시각으로 덮어쓴다.
     */
    public void markNotificationSent(LocalDateTime sentAt) {
        if (sentAt == null) {
            throw new BaseNullPointerException("공지 알림 발송 시각은 null일 수 없습니다.");
        }
        this.notificationSentAt = sentAt;
    }

    private void validateText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new BaseException(field + "은 필수입니다.");
        }
        int length = TextLengthCounter.count(value);
        if (length > maxLength) {
            throw new BaseException("%s은 최대 %d자까지 입력 가능합니다. length: %d"
                .formatted(field, maxLength, length));
        }
    }
}
