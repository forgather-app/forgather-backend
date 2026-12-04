package com.forgather.domain.notification.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertAll;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;

import com.forgather.container.TestOnContainer;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.notification.model.Notification;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.repository.NotificationRepository;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.NotificationFixture;

/**
 * 대상 삭제 트랜잭션과 알림 soft delete 트랜잭션의 분리를 검증한다.
 * 커밋 이후 동작을 봐야 하므로 테스트를 @Transactional로 감싸지 않고, TransactionTemplate으로 기능 트랜잭션을 연다.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = "/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class NotificationDeleteRequestedEventListenerTest extends TestOnContainer {

    private static final Long NOTICE_ID = 7L;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    private Notification notice;
    private Notification otherNotice;
    private Notification guestBook;

    @BeforeEach
    void setUp() {
        Host host = hostRepository.save(HostFixture.createHost());
        notice = notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(host, NOTICE_ID));
        otherNotice =
            notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(host, NOTICE_ID + 1));
        guestBook = notificationRepository.save(NotificationFixture.createNotificationWithHost(host));
    }

    private NotificationDeleteRequestedEvent noticeDeleteEvent(Long noticeId) {
        return new NotificationDeleteRequestedEvent(
            NotificationType.NOTICE_PUBLISHED, NotificationTarget.notice(noticeId));
    }

    private boolean isDeleted(Notification notification) {
        Long count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM notification WHERE id = ? AND deleted_at IS NOT NULL", Long.class,
            notification.getId());
        return count != null && count == 1;
    }

    @DisplayName("기능 트랜잭션이 커밋된 뒤에만 같은 종류·대상의 알림이 삭제되고 다른 알림은 남는다")
    @Test
    void deleteNotificationsAfterCommit() {
        // when
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(noticeDeleteEvent(NOTICE_ID));
            assertThat(isDeleted(notice)).isFalse();
        });

        // then
        assertAll(
            () -> assertThat(isDeleted(notice)).isTrue(),
            () -> assertThat(isDeleted(otherNotice)).isFalse(),
            () -> assertThat(isDeleted(guestBook)).isFalse()
        );
    }

    @DisplayName("기능 트랜잭션이 롤백되면 알림을 삭제하지 않는다")
    @Test
    void doNotDeleteNotificationsWhenRolledBack() {
        // when
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(noticeDeleteEvent(NOTICE_ID));
            status.setRollbackOnly();
        });

        // then
        assertThat(isDeleted(notice)).isFalse();
    }

    @DisplayName("트랜잭션 밖에서 발행하면 즉시 알림을 삭제한다")
    @Test
    void deleteNotificationsImmediatelyWithoutTransaction() {
        // when
        eventPublisher.publishEvent(noticeDeleteEvent(NOTICE_ID));

        // then
        assertThat(isDeleted(notice)).isTrue();
    }

    @DisplayName("삭제할 알림이 없어도 예외 없이 끝난다")
    @Test
    void doNothingWhenNoNotificationMatches() {
        // when & then
        assertThatCode(() -> transactionTemplate.executeWithoutResult(
            status -> eventPublisher.publishEvent(noticeDeleteEvent(NOTICE_ID + 100))))
            .doesNotThrowAnyException();
        assertThat(isDeleted(notice)).isFalse();
    }
}
