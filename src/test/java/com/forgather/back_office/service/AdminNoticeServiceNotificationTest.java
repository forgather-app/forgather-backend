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
import com.forgather.back_office.dto.SendNoticeNotificationRequest;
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
    private static final SendNoticeNotificationRequest NOTIFICATION_REQUEST =
        new SendNoticeNotificationRequest("점검 안내", "새벽 2시부터 4시까지 서비스를 이용할 수 없어요.");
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

    private List<String> notificationTitles(Long noticeId) {
        return jdbcTemplate.queryForList("SELECT title FROM notification WHERE type = 'NOTICE_PUBLISHED' "
            + "AND target_key = ? ORDER BY host_id", String.class, String.valueOf(noticeId));
    }

    private List<String> notificationBodies(Long noticeId) {
        return jdbcTemplate.queryForList("SELECT body FROM notification WHERE type = 'NOTICE_PUBLISHED' "
            + "AND target_key = ? ORDER BY host_id", String.class, String.valueOf(noticeId));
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

    @DisplayName("공지 알림을 보내면 탈퇴하지 않은 호스트에게 관리자가 쓴 제목·본문으로 한 건씩 만들고 생성 건수와 발송 시각을 돌려준다")
    @Test
    void sendNotificationToAllActiveHosts() {
        // given
        Host first = saveHost();
        Host second = saveHost();
        saveWithdrawnHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);

        // when
        AdminNoticeNotificationResponse response =
            adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);

        // then
        assertAll(
            () -> assertThat(response.noticeId()).isEqualTo(notice.id()),
            () -> assertThat(response.createdCount()).isEqualTo(2),
            () -> assertThat(response.notificationSentAt()).isNotNull(),
            () -> assertThat(notifiedHostIds(notice.id())).containsExactly(first.getId(), second.getId()),
            () -> assertThat(notificationTitles(notice.id())).containsOnly(NOTIFICATION_REQUEST.title()),
            () -> assertThat(notificationBodies(notice.id())).containsOnly(NOTIFICATION_REQUEST.body()),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isNotNull()
        );
    }

    @DisplayName("같은 공지 알림을 다시 보내면 이미 받은 호스트는 건너뛰고 그 사이 가입한 호스트에게만 새 문구로 만들며 발송 시각을 갱신한다")
    @Test
    void resendNotificationOnlyToHostsJoinedLater() {
        // given
        Host existing = saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);
        overwriteNotificationSentAt(notice.id(), PREVIOUS_SENT_AT);
        Host joinedLater = saveHost();
        SendNoticeNotificationRequest rewritten = new SendNoticeNotificationRequest("점검 시간 변경", "새벽 3시부터 5시까지예요.");

        // when
        AdminNoticeNotificationResponse response = adminNoticeService.sendNotification(notice.id(), rewritten);

        // then
        assertAll(
            () -> assertThat(response.createdCount()).isEqualTo(1),
            () -> assertThat(notifiedHostIds(notice.id())).containsExactly(existing.getId(), joinedLater.getId()),
            () -> assertThat(notificationTitles(notice.id()))
                .containsExactly(NOTIFICATION_REQUEST.title(), rewritten.title()),
            () -> assertThat(notificationBodies(notice.id()))
                .containsExactly(NOTIFICATION_REQUEST.body(), rewritten.body()),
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
        adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);
        overwriteNotificationSentAt(notice.id(), PREVIOUS_SENT_AT);

        // when
        AdminNoticeNotificationResponse response =
            adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);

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
        AdminNoticeNotificationResponse response =
            adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);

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
        assertThatThrownBy(() -> adminNoticeService.sendNotification(missingNoticeId, NOTIFICATION_REQUEST))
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
        assertThatThrownBy(() -> adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST))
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
                return adminNoticeService.sendNotification(noticeId, NOTIFICATION_REQUEST);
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
            adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);
            status.setRollbackOnly();
        });

        // then
        assertAll(
            () -> assertThat(countNoticeNotifications(notice.id())).isZero(),
            () -> assertThat(persistedNotificationSentAt(notice.id())).isNull()
        );
    }

    /**
     * 발송이 공지 행을 잠근 채 커밋을 기다리는 동안 다른 요청이 같은 공지를 수정한다.
     * 수정이 잠금 없이 읽으면 커밋 전의 빈 발송 시각을 읽고, 발송이 커밋된 뒤 모든 열을 UPDATE하며 그 값을 지운다.
     */
    @DisplayName("공지를 보내는 중에 같은 공지를 수정해도 수정은 발송이 끝난 뒤 실행되어 발송 시각을 지우지 않는다")
    @Test
    void keepNotificationSentAtWhenNoticeUpdatedDuringSend() throws Exception {
        // given
        saveHost();
        AdminNoticeDetailResponse notice = createNotice(NOTICE_TITLE);
        String updatedTitle = "12월 정기 점검 안내";
        CountDownLatch sent = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        // when
        try {
            Future<?> sending = executor.submit(() -> new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> {
                    adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);
                    sent.countDown();
                    awaitWithoutInterruption(commit);
                }));
            assertThat(sent.await(10, TimeUnit.SECONDS)).isTrue();
            Future<?> updating = executor.submit(() ->
                adminNoticeService.update(notice.id(), new UpdateNoticeRequest(updatedTitle, null)));
            awaitQueryOnNoticeFromOtherConnection();
            commit.countDown();
            sending.get(30, TimeUnit.SECONDS);
            updating.get(30, TimeUnit.SECONDS);
        } finally {
            commit.countDown();
            executor.shutdownNow();
        }

        // then
        assertAll(
            () -> assertThat(persistedNotificationSentAt(notice.id())).isNotNull(),
            () -> assertThat(jdbcTemplate.queryForObject("SELECT title FROM notice WHERE id = ?", String.class,
                notice.id())).isEqualTo(updatedTitle)
        );
    }

    private static void awaitWithoutInterruption(CountDownLatch latch) {
        try {
            if (!latch.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("커밋 신호를 받지 못했습니다.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * 다른 연결이 공지 행을 읽거나 고치는 문장을 실행하기 시작할 때까지 기다린다.
     * 잠금 대기 목록(INNODB_TRX)은 PROCESS 권한이 필요하므로, 같은 계정의 연결이 보이는 PROCESSLIST로 확인한다.
     */
    private void awaitQueryOnNoticeFromOtherConnection() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (count("SELECT COUNT(*) FROM information_schema.PROCESSLIST WHERE ID <> CONNECTION_ID() "
            + "AND COMMAND = 'Query' AND (INFO LIKE '%from notice%' OR INFO LIKE '%update notice%')") == 0) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("공지를 수정하는 요청이 실행되지 않았습니다.");
            }
            Thread.sleep(20);
        }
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
        adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);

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
        adminNoticeService.sendNotification(deletedNotice.id(), NOTIFICATION_REQUEST);
        adminNoticeService.sendNotification(keptNotice.id(), NOTIFICATION_REQUEST);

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
        adminNoticeService.sendNotification(notice.id(), NOTIFICATION_REQUEST);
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
