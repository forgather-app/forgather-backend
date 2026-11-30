package com.forgather.back_office.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;

import com.forgather.back_office.dto.AdminNoticeDetailResponse;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.dto.UpdateNoticeRequest;
import com.forgather.container.TestOnContainer;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.notification.repository.NotificationSettingRepository;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.NotificationSettingFixture;
import com.forgather.global.exception.NotFoundException;

/**
 * 공지 등록·삭제 트랜잭션이 커밋된 뒤 호스트 전원 알림이 만들어지고 숨겨지는지 검증한다.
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
    private NotificationSettingRepository notificationSettingRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AdminNoticeDetailResponse createNotice(String title) {
        return adminNoticeService.create(new RegisterNoticeRequest(title, "점검 시간은 새벽 2시부터 4시까지입니다."));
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

    @DisplayName("공지를 등록하면 커밋 뒤 탈퇴하지 않은 호스트마다 공지 제목 본문의 알림이 한 건씩 생성된다")
    @Test
    void createNotificationsForActiveHosts() {
        // given
        Host first = saveHost();
        Host second = saveHost();

        // when
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);

        // then
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT * FROM notification ORDER BY host_id");
        assertAll(
            () -> assertThat(rows).extracting(row -> ((Number)row.get("host_id")).longValue())
                .containsExactly(first.getId(), second.getId()),
            () -> assertThat(rows).allSatisfy(row -> assertAll(
                () -> assertThat(row.get("type")).isEqualTo("NOTICE_PUBLISHED"),
                () -> assertThat(row.get("title")).isEqualTo("공지가 도착했어요."),
                () -> assertThat(row.get("body")).isEqualTo(NOTICE_TITLE),
                () -> assertThat(row.get("target_type")).isEqualTo("NOTICE"),
                () -> assertThat(row.get("target_key")).isEqualTo(String.valueOf(notice.id())),
                () -> assertThat(row.get("dedupe_key"))
                    .isEqualTo("NOTICE:%d:%s".formatted(notice.id(), row.get("host_id")))
            ))
        );
    }

    @DisplayName("공지 알림은 탈퇴한 호스트를 제외하고 푸시 설정을 끈 호스트에게는 생성된다")
    @Test
    void excludeWithdrawnAndIncludePushDisabledHosts() {
        // given
        Host active = saveHost();
        Host pushDisabled = saveHost();
        notificationSettingRepository.save(NotificationSettingFixture.createDisabled(pushDisabled));
        Host withdrawn = saveHost();
        jdbcTemplate.update("UPDATE host SET deleted_at = NOW() WHERE id = ?", withdrawn.getId());

        // when
        createNotice(NOTICE_TITLE);

        // then
        assertThat(jdbcTemplate.queryForList("SELECT host_id FROM notification ORDER BY host_id", Long.class))
            .containsExactly(active.getId(), pushDisabled.getId());
    }

    @DisplayName("공지 등록 트랜잭션이 롤백되면 공지와 알림 모두 생성되지 않는다")
    @Test
    void doNotCreateNotificationsWhenRegistrationRolledBack() {
        // given
        saveHost();

        // when
        transactionTemplate.executeWithoutResult(status -> {
            createNotice(NOTICE_TITLE);
            status.setRollbackOnly();
        });

        // then
        assertAll(
            () -> assertThat(count("SELECT COUNT(*) FROM notice")).isZero(),
            () -> assertThat(count("SELECT COUNT(*) FROM notification")).isZero()
        );
    }

    @DisplayName("공지를 수정해도 알림은 새로 생성되지 않는다")
    @Test
    void doNotCreateNotificationsWhenUpdated() {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);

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
        Long missingNoticeId = notice.id() + 100;

        // when & then
        assertThatThrownBy(() -> adminNoticeService.delete(missingNoticeId))
            .isInstanceOf(NotFoundException.class);
        assertThat(countDeletedNoticeNotifications(notice.id())).isZero();
    }
}
