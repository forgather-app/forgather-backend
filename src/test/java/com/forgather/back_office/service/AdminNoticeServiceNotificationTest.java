package com.forgather.back_office.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.forgather.back_office.dto.AdminNoticeDetailResponse;
import com.forgather.back_office.dto.AdminNoticeNotificationResponse;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.dto.UpdateNoticeRequest;
import com.forgather.container.TestOnContainer;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.fixture.HostFixture;
import com.forgather.global.exception.NotFoundException;

/**
 * 관리자가 고른 공지의 알림을 호스트 전원에게 보내는 흐름과, 공지 등록·수정·삭제가 알림에 주는 영향을 검증한다.
 * 알림 생성과 발송 시각 기록이 한 트랜잭션에서 커밋되는지, 삭제 트랜잭션이 커밋된 뒤 알림이 숨겨지는지 봐야 하므로
 * {@code @Transactional} 대신 cleanup.sql로 격리하고, 네이티브 INSERT로 만든 알림 행은 SQL로 확인한다.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = "/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class AdminNoticeServiceNotificationTest extends TestOnContainer {

    private static final String NOTICE_TITLE = "11월 정기 점검 안내";
    private static final LocalDateTime PREVIOUS_SENT_AT = LocalDateTime.of(2026, 1, 1, 0, 0);

    @Autowired
    private AdminNoticeService adminNoticeService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AdminNoticeDetailResponse createNotice(String title) {
        return adminNoticeService.create(new RegisterNoticeRequest(title, "점검 시간은 새벽 2시부터 4시까지입니다."));
    }

    private Host saveHost() {
        return hostRepository.save(HostFixture.createHost());
    }

    private Host saveWithdrawnHost() {
        Host host = HostFixture.createHost();
        host.delete();
        return hostRepository.save(host);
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

    private List<Long> notifiedHostIds(Long noticeId) {
        return jdbcTemplate.queryForList("SELECT host_id FROM notification WHERE target_type = 'NOTICE' "
            + "AND target_key = ? ORDER BY host_id", Long.class, String.valueOf(noticeId));
    }

    private LocalDateTime persistedNotificationSentAt(Long noticeId) {
        return jdbcTemplate.queryForObject("SELECT notification_sent_at FROM notice WHERE id = ?",
            LocalDateTime.class, noticeId);
    }

    /**
     * 발송 시각은 초 단위로 저장되어 테스트 안의 두 발송이 같은 값이 되기 쉽다.
     * 이전 발송 시각을 과거로 옮겨 두어, 재발송이 시각을 바꿨는지 유지했는지를 구분한다.
     */
    private void overwriteNotificationSentAt(Long noticeId, LocalDateTime sentAt) {
        jdbcTemplate.update("UPDATE notice SET notification_sent_at = ? WHERE id = ?", sentAt, noticeId);
    }

    @DisplayName("공지 알림을 보내면 탈퇴하지 않은 호스트에게 한 건씩 만들고 생성 건수와 발송 시각을 돌려준다")
    @Test
    void sendNotificationToAllActiveHosts() {
        // given
        Host first = saveHost();
        Host second = saveHost();
        saveWithdrawnHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);

        // when
        AdminNoticeNotificationResponse response = adminNoticeService.sendNotification(notice.id());

        // then
        assertAll(
            () -> assertThat(response.noticeId()).isEqualTo(notice.id()),
            () -> assertThat(response.createdCount()).isEqualTo(2),
            () -> assertThat(response.notificationSentAt()).isNotNull(),
            () -> assertThat(notifiedHostIds(notice.id())).containsExactly(first.getId(), second.getId()),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isNotNull()
        );
    }

    @DisplayName("같은 공지 알림을 다시 보내면 이미 받은 호스트는 건너뛰고 그 사이 가입한 호스트에게만 만들며 발송 시각을 갱신한다")
    @Test
    void resendNotificationOnlyToHostsJoinedLater() {
        // given
        Host existing = saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        adminNoticeService.sendNotification(notice.id());
        overwriteNotificationSentAt(notice.id(), PREVIOUS_SENT_AT);
        Host joinedLater = saveHost();

        // when
        AdminNoticeNotificationResponse response = adminNoticeService.sendNotification(notice.id());

        // then
        assertAll(
            () -> assertThat(response.createdCount()).isEqualTo(1),
            () -> assertThat(notifiedHostIds(notice.id())).containsExactly(existing.getId(), joinedLater.getId()),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isAfter(PREVIOUS_SENT_AT),
            () -> assertThat(response.notificationSentAt()).isEqualTo(persistedNotificationSentAt(notice.id()))
        );
    }

    @DisplayName("다시 보내도 새로 만든 알림이 없으면 이전 발송 시각을 바꾸지 않는다")
    @Test
    void keepNotificationSentAtWhenNothingCreated() {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        adminNoticeService.sendNotification(notice.id());
        overwriteNotificationSentAt(notice.id(), PREVIOUS_SENT_AT);

        // when
        AdminNoticeNotificationResponse response = adminNoticeService.sendNotification(notice.id());

        // then
        assertAll(
            () -> assertThat(response.createdCount()).isZero(),
            () -> assertThat(response.notificationSentAt()).isEqualTo(PREVIOUS_SENT_AT),
            () -> assertThat(countNoticeNotifications(notice.id())).isEqualTo(1),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isEqualTo(PREVIOUS_SENT_AT)
        );
    }

    @DisplayName("탈퇴하지 않은 호스트가 없으면 알림을 만들지 않고 발송 시각도 기록하지 않는다")
    @Test
    void doNotMarkNotificationSentWhenNoActiveHost() {
        // given
        saveWithdrawnHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);

        // when
        AdminNoticeNotificationResponse response = adminNoticeService.sendNotification(notice.id());

        // then
        assertAll(
            () -> assertThat(response.createdCount()).isZero(),
            () -> assertThat(response.notificationSentAt()).isNull(),
            () -> assertThat(count("SELECT COUNT(*) FROM notification")).isZero(),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isNull()
        );
    }

    @DisplayName("존재하지 않는 공지의 알림을 보내면 예외를 던지고 알림을 만들지 않는다")
    @Test
    void rejectSendingNotificationOfMissingNotice() {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        Long missingNoticeId = notice.id() + 100;

        // when & then
        assertThatThrownBy(() -> adminNoticeService.sendNotification(missingNoticeId))
            .isInstanceOf(NotFoundException.class);
        assertThat(count("SELECT COUNT(*) FROM notification")).isZero();
    }

    @DisplayName("삭제된 공지의 알림을 보내면 예외를 던지고 알림을 만들지 않는다")
    @Test
    void rejectSendingNotificationOfDeletedNotice() {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        adminNoticeService.delete(notice.id());

        // when & then
        assertThatThrownBy(() -> adminNoticeService.sendNotification(notice.id()))
            .isInstanceOf(NotFoundException.class);
        assertAll(
            () -> assertThat(count("SELECT COUNT(*) FROM notification")).isZero(),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isNull()
        );
    }

    /**
     * 같은 공지를 두 요청이 동시에 보내는 경합을 여러 번 반복한다. 공지 행을 잠그지 않으면 REPEATABLE READ의
     * INSERT … SELECT가 서로의 공유 next-key 락을 기다리다 매번 데드락으로 끝났다(수정 전 5회 중 5회).
     */
    @DisplayName("같은 공지 알림을 동시에 보내면 발송이 차례로 실행되어 한 요청만 전원에게 만들고 다른 요청은 0건으로 성공한다")
    @Test
    void serializeConcurrentSendsOfSameNotice() throws Exception {
        // given
        int hostCount = 200;
        int rounds = 5;
        for (int i = 0; i < hostCount; i++) {
            saveHost();
        }
        List<Long> noticeIds = new ArrayList<>();
        for (int round = 0; round < rounds; round++) {
            noticeIds.add(createNotice(NOTICE_TITLE + " " + round).id());
        }

        // when
        List<List<Integer>> createdCounts = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (Long noticeId : noticeIds) {
                createdCounts.add(sendTwiceConcurrently(executor, noticeId));
            }
        } finally {
            executor.shutdownNow();
        }

        // then
        assertAll(
            () -> assertThat(createdCounts).allSatisfy(counts ->
                assertThat(counts).containsExactlyInAnyOrder(hostCount, 0)),
            () -> assertThat(noticeIds).allSatisfy(noticeId ->
                assertThat(countNoticeNotifications(noticeId)).isEqualTo(hostCount))
        );
    }

    /**
     * 두 스레드가 동시에 발송하도록 출발을 맞춘다. 한쪽이라도 예외로 끝나면 그 예외를 그대로 던져 테스트를 실패시킨다.
     */
    private List<Integer> sendTwiceConcurrently(ExecutorService executor, Long noticeId) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<AdminNoticeNotificationResponse>> futures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return adminNoticeService.sendNotification(noticeId);
            }));
        }
        ready.await();
        start.countDown();
        List<Integer> createdCounts = new ArrayList<>();
        for (Future<AdminNoticeNotificationResponse> future : futures) {
            createdCounts.add(future.get(30, TimeUnit.SECONDS).createdCount());
        }
        return createdCounts;
    }

    @DisplayName("발송을 감싼 트랜잭션이 롤백되면 알림과 발송 시각이 함께 남지 않는다")
    @Test
    void rollbackNotificationsTogetherWithNotificationSentAt() {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);

        // when
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            adminNoticeService.sendNotification(notice.id());
            status.setRollbackOnly();
        });

        // then
        assertAll(
            () -> assertThat(countNoticeNotifications(notice.id())).isZero(),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isNull()
        );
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
            () -> assertThat(count("SELECT COUNT(*) FROM notification")).isZero(),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isNull()
        );
    }

    @DisplayName("공지를 수정해도 알림은 새로 생성되지 않는다")
    @Test
    void doNotCreateNotificationsWhenUpdated() {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        adminNoticeService.sendNotification(notice.id());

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
        adminNoticeService.sendNotification(deletedNotice.id());
        adminNoticeService.sendNotification(keptNotice.id());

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
        adminNoticeService.sendNotification(notice.id());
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
