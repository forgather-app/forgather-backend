package com.forgather.back_office.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import com.forgather.back_office.dto.AdminNoticeDetailResponse;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.dto.UpdateNoticeRequest;
import com.forgather.container.TestOnContainer;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.fixture.HostFixture;
import com.forgather.global.exception.NotFoundException;

/**
 * 공지 등록·수정이 알림을 만들지 않고, 공지 삭제 트랜잭션이 커밋된 뒤 그 공지의 알림이 숨겨지는지 검증한다.
 * 공지를 가리키는 알림이 있는 상태는 알림 행을 직접 넣어 만든다.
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
    private JdbcTemplate jdbcTemplate;

    private AdminNoticeDetailResponse createNotice(String title) {
        return adminNoticeService.create(
            new RegisterNoticeRequest(title, "점검 시간은 새벽 2시부터 4시까지입니다.", null));
    }

    /**
     * 탈퇴하지 않은 호스트마다 이 공지를 가리키는 알림이 한 건씩 있는 상태를 만든다.
     * 공지를 가리키는 알림을 만드는 운영 경로가 지금은 없으므로 행을 직접 넣는다.
     */
    private void sendNoticeNotification(Long noticeId) {
        jdbcTemplate.update("""
            INSERT INTO notification
                (host_id, type, title, body, target_type, target_key, dedupe_key, created_at, updated_at)
            SELECT h.id, 'NOTICE_PUBLISHED', '공지 알림', '공지 알림 본문', 'NOTICE', ?, CONCAT('NOTICE:', ?, ':', h.id),
                NOW(), NOW()
            FROM host h
            WHERE h.deleted_at IS NULL
            """, String.valueOf(noticeId), noticeId);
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
        adminNoticeService.update(notice.id(), new UpdateNoticeRequest("12월 정기 점검 안내", null, null));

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
