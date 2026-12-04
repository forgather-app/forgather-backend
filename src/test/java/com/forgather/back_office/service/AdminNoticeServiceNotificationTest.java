package com.forgather.back_office.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import com.forgather.back_office.dto.AdminNoticeDetailResponse;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.dto.UpdateNoticeRequest;
import com.forgather.container.TestOnContainer;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.notification.event.NotificationBroadcastRequestedEvent;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.NotificationBroadcastCommandFixture;
import com.forgather.global.exception.NotFoundException;

/**
 * 공지 등록·수정이 알림을 만들지 않고, 공지 삭제 트랜잭션이 커밋된 뒤 그 공지의 알림이 숨겨지는지 검증한다.
 * 공지 알림은 관리자가 고른 공지에만 수동으로 보내므로, 보낸 상태는 전원 알림 이벤트를 직접 발행해 만든다.
 * 커밋 이후 동작을 봐야 하므로 @Transactional 대신 cleanup.sql로 격리하고, 행은 SQL로 확인한다.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = "/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class AdminNoticeServiceNotificationTest extends TestOnContainer {

    private static final String NOTICE_TITLE = "11월 정기 점검 안내";

    @Autowired
    private AdminNoticeService adminNoticeService;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AdminNoticeDetailResponse createNotice(String title) {
        return adminNoticeService.create(new RegisterNoticeRequest(title, "점검 시간은 새벽 2시부터 4시까지입니다."));
    }

    /**
     * 관리자가 고른 공지의 알림을 보낸 상태를 만든다. 트랜잭션 밖에서 발행하므로 리스너가 즉시 알림을 만든다.
     */
    private void sendNoticeNotification(Long noticeId) {
        eventPublisher.publishEvent(new NotificationBroadcastRequestedEvent(
            NotificationBroadcastCommandFixture.createNoticeCommand(noticeId)));
    }

    private Host saveHost() {
        return hostRepository.save(HostFixture.createHost());
    }

    private long count(String sql, Object... args) {
        Long count = jdbcTemplate.queryForObject(sql, Long.class, args);
        return count == null ? 0 : count;
    }

    private long countNoticeNotifications(Long noticeId) {
        return count("SELECT COUNT(*) FROM notification WHERE target_type = 'NOTICE' AND target_key = ?",
            String.valueOf(noticeId));
    }

    private long countDeletedNoticeNotifications(Long noticeId) {
        return count("SELECT COUNT(*) FROM notification WHERE target_type = 'NOTICE' AND target_key = ? "
            + "AND deleted_at IS NOT NULL", String.valueOf(noticeId));
    }

    @DisplayName("공지를 등록해도 호스트에게 알림이 생성되지 않는다")
    @Test
    void doNotCreateNotificationsWhenCreated() {
        // given
        saveHost();

        // when
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);

        // then
        assertAll(
            () -> assertThat(count("SELECT COUNT(*) FROM notice WHERE id = ?", notice.id())).isEqualTo(1),
            () -> assertThat(count("SELECT COUNT(*) FROM notification")).isZero()
        );
    }

    @DisplayName("공지를 수정해도 알림은 새로 생성되지 않는다")
    @Test
    void doNotCreateNotificationsWhenUpdated() {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        sendNoticeNotification(notice.id());

        // when
        adminNoticeService.update(notice.id(), new UpdateNoticeRequest("12월 정기 점검 안내", null));

        // then
        assertThat(count("SELECT COUNT(*) FROM notification")).isEqualTo(1);
    }

    @DisplayName("공지를 삭제하면 커밋 뒤 그 공지의 알림만 삭제되고 다른 공지의 알림은 남는다")
    @Test
    void deleteNotificationsOfDeletedNotice() {
        // given
        saveHost();
        saveHost();
        AdminNoticeDetailResponse deletedNotice = createNotice(NOTICE_TITLE);
        AdminNoticeDetailResponse keptNotice = createNotice("12월 정기 점검 안내");
        sendNoticeNotification(deletedNotice.id());
        sendNoticeNotification(keptNotice.id());

        // when
        adminNoticeService.delete(deletedNotice.id());

        // then
        assertAll(
            () -> assertThat(countDeletedNoticeNotifications(deletedNotice.id())).isEqualTo(2),
            () -> assertThat(countNoticeNotifications(keptNotice.id())).isEqualTo(2),
            () -> assertThat(countDeletedNoticeNotifications(keptNotice.id())).isZero()
        );
    }

    @DisplayName("존재하지 않는 공지를 삭제하면 예외를 던지고 알림은 그대로 남는다")
    @Test
    void keepNotificationsWhenDeletingMissingNotice() {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        sendNoticeNotification(notice.id());
        Long missingNoticeId = notice.id() + 100;

        // when & then
        assertThatThrownBy(() -> adminNoticeService.delete(missingNoticeId))
            .isInstanceOf(NotFoundException.class);
        assertAll(
            () -> assertThat(countNoticeNotifications(notice.id())).isEqualTo(1),
            () -> assertThat(countDeletedNoticeNotifications(notice.id())).isZero()
        );
    }
}
