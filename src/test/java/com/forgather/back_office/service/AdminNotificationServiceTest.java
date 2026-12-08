package com.forgather.back_office.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;

import com.forgather.back_office.dto.AdminNotificationBroadcastResponse;
import com.forgather.back_office.dto.AdminNotificationBroadcastsResponse;
import com.forgather.back_office.dto.SendNotificationRequest;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.repository.AdminUserRepository;
import com.forgather.container.TestOnContainer;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.fixture.AdminUserFixture;
import com.forgather.fixture.HostFixture;
import com.forgather.global.exception.ConflictException;

/**
 * 관리자가 보낸 알림이 탈퇴하지 않은 호스트 전원에게 만들어지고 발송 이력이 남는지 검증한다.
 * 호스트 전원 알림은 네이티브 INSERT … SELECT로 만들어지므로 행은 SQL로 확인하고, @Transactional 대신 cleanup.sql로 격리한다.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = "/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class AdminNotificationServiceTest extends TestOnContainer {

    private static final String TITLE = "12월 정기 점검 안내";
    private static final String BODY = "12월 10일 새벽 2시부터 4시까지 서비스를 이용할 수 없어요.";
    private static final String LINK = "https://forgather.app/notices/7";
    private static final SendNotificationRequest REQUEST =
        new SendNotificationRequest(TITLE, BODY, NotificationTargetType.NOTICE, LINK);

    @Autowired
    private AdminNotificationService adminNotificationService;

    @Autowired
    private AdminUserRepository adminUserRepository;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AdminUser admin;

    @BeforeEach
    void setUp() {
        admin = adminUserRepository.save(AdminUserFixture.createAdminUser("알림 관리자"));
    }

    private Host saveHost() {
        return hostRepository.save(HostFixture.createHost());
    }

    private Host saveWithdrawnHost() {
        Host host = saveHost();
        jdbcTemplate.update("UPDATE host SET deleted_at = NOW() WHERE id = ?", host.getId());
        return host;
    }

    private List<Map<String, Object>> notificationRows() {
        return jdbcTemplate.queryForList("SELECT * FROM notification ORDER BY id");
    }

    private List<Map<String, Object>> broadcastRows() {
        return jdbcTemplate.queryForList("SELECT * FROM notification_broadcast ORDER BY id");
    }

    private long countNotificationsOf(Host host) {
        Long count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM notification WHERE host_id = ?", Long.class, host.getId());
        return count == null ? 0 : count;
    }

    @DisplayName("알림을 보내면 탈퇴하지 않은 호스트마다 관리자가 쓴 제목·본문·분류·링크로 한 건씩 만든다")
    @Test
    void sendToAllActiveHosts() {
        // given
        Host first = saveHost();
        Host second = saveHost();
        saveWithdrawnHost();

        // when
        AdminNotificationBroadcastResponse response = adminNotificationService.send(REQUEST, admin);

        // then
        List<Map<String, Object>> rows = notificationRows();
        assertAll(
            () -> assertThat(response.createdCount()).isEqualTo(2),
            () -> assertThat(rows).extracting(row -> ((Number)row.get("host_id")).longValue())
                .containsExactly(first.getId(), second.getId()),
            () -> assertThat(rows).allSatisfy(row -> assertAll(
                () -> assertThat(row.get("type")).isEqualTo("ADMIN_MESSAGE"),
                () -> assertThat(row.get("title")).isEqualTo(TITLE),
                () -> assertThat(row.get("body")).isEqualTo(BODY),
                () -> assertThat(row.get("target_type")).isEqualTo("NOTICE"),
                () -> assertThat(row.get("target_key")).isNull(),
                () -> assertThat(row.get("link")).isEqualTo(LINK),
                () -> assertThat(row.get("dedupe_key"))
                    .isEqualTo("BROADCAST:%d:%s".formatted(response.id(), row.get("host_id"))),
                () -> assertThat(row.get("read_at")).isNull()
            ))
        );
    }

    @DisplayName("알림을 보내면 발송한 관리자와 내용, 만들어진 알림 수가 발송 이력으로 남는다")
    @Test
    void recordBroadcast() {
        // given
        saveHost();
        saveHost();

        // when
        AdminNotificationBroadcastResponse response = adminNotificationService.send(REQUEST, admin);

        // then
        List<Map<String, Object>> rows = broadcastRows();
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.getFirst();
        assertAll(
            () -> assertThat(((Number)row.get("id")).longValue()).isEqualTo(response.id()),
            () -> assertThat(((Number)row.get("admin_user_id")).longValue()).isEqualTo(admin.getId()),
            () -> assertThat(row.get("title")).isEqualTo(TITLE),
            () -> assertThat(row.get("body")).isEqualTo(BODY),
            () -> assertThat(row.get("target_type")).isEqualTo("NOTICE"),
            () -> assertThat(row.get("link")).isEqualTo(LINK),
            () -> assertThat(((Number)row.get("created_count")).intValue()).isEqualTo(2),
            () -> assertThat(response.adminName()).isEqualTo(admin.getUsername())
        );
    }

    @DisplayName("분류와 링크 없이 보내면 알림과 발송 이력의 분류·링크를 비워 저장한다")
    @Test
    void sendWithoutTargetTypeAndLink() {
        // given
        saveHost();

        // when
        adminNotificationService.send(new SendNotificationRequest(TITLE, BODY, null, null), admin);

        // then
        Map<String, Object> notification = notificationRows().getFirst();
        Map<String, Object> broadcast = broadcastRows().getFirst();
        assertAll(
            () -> assertThat(notification.get("target_type")).isNull(),
            () -> assertThat(notification.get("link")).isNull(),
            () -> assertThat(broadcast.get("target_type")).isNull(),
            () -> assertThat(broadcast.get("link")).isNull()
        );
    }

    @DisplayName("같은 내용을 두 번 보내면 발송마다 호스트 전원에게 새 알림을 만든다")
    @Test
    void sendTwiceCreatesNotificationsTwice() {
        // given
        Host host = saveHost();
        Host other = saveHost();

        // when
        adminNotificationService.send(REQUEST, admin);
        AdminNotificationBroadcastResponse second = adminNotificationService.send(REQUEST, admin);

        // then
        assertAll(
            () -> assertThat(second.createdCount()).isEqualTo(2),
            () -> assertThat(countNotificationsOf(host)).isEqualTo(2),
            () -> assertThat(countNotificationsOf(other)).isEqualTo(2),
            () -> assertThat(broadcastRows()).hasSize(2)
        );
    }

    @DisplayName("탈퇴하지 않은 호스트가 없으면 알림을 만들지 않고 발송 건수 0의 이력을 남긴다")
    @Test
    void sendWithoutActiveHost() {
        // given
        saveWithdrawnHost();

        // when
        AdminNotificationBroadcastResponse response = adminNotificationService.send(REQUEST, admin);

        // then
        assertAll(
            () -> assertThat(response.createdCount()).isZero(),
            () -> assertThat(notificationRows()).isEmpty(),
            () -> assertThat(broadcastRows()).singleElement()
                .satisfies(row -> assertThat(((Number)row.get("created_count")).intValue()).isZero())
        );
    }

    @DisplayName("발송을 감싼 트랜잭션이 롤백되면 알림과 발송 이력이 함께 남지 않는다")
    @Test
    void rollbackTogether() {
        // given
        saveHost();

        // when
        transactionTemplate.executeWithoutResult(status -> {
            adminNotificationService.send(REQUEST, admin);
            status.setRollbackOnly();
        });

        // then
        assertAll(
            () -> assertThat(notificationRows()).isEmpty(),
            () -> assertThat(broadcastRows()).isEmpty()
        );
    }

    /**
     * 발송마다 중복 방지 키가 달라 서로를 건너뛰지 않는다. 다만 두 INSERT … SELECT가 같은 인덱스 구간을 잠그면
     * 한쪽이 데드락으로 끝날 수 있고, 그때는 409(ConflictException)로 바뀌며 그 발송의 알림과 이력은 남지 않는다.
     * 어느 경우든 성공한 발송 수만큼만 호스트마다 알림이 만들어져야 한다.
     */
    @DisplayName("두 발송이 동시에 실행되면 성공한 발송마다 호스트 전원에게 한 건씩 만들고 실패한 발송은 충돌 예외로 끝나 흔적을 남기지 않는다")
    @Test
    void sendConcurrently() throws Exception {
        // given
        Host first = saveHost();
        Host second = saveHost();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        // when
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    try {
                        adminNotificationService.send(REQUEST, admin);
                        return true;
                    } catch (ConflictException e) {
                        return false;
                    }
                }));
            }
            start.countDown();
            long succeeded = 0;
            for (Future<Boolean> future : futures) {
                if (future.get(30, TimeUnit.SECONDS)) {
                    succeeded++;
                }
            }

            // then
            long expected = succeeded;
            assertAll(
                () -> assertThat(expected).isGreaterThanOrEqualTo(1),
                () -> assertThat(countNotificationsOf(first)).isEqualTo(expected),
                () -> assertThat(countNotificationsOf(second)).isEqualTo(expected),
                () -> assertThat(broadcastRows()).hasSize((int)expected)
            );
        } finally {
            executor.shutdownNow();
        }
    }

    @DisplayName("발송 이력은 최근에 보낸 순서로 조회된다")
    @Test
    void getBroadcastsLatestFirst() {
        // given
        saveHost();
        adminNotificationService.send(new SendNotificationRequest("첫 번째 알림", BODY, null, null), admin);
        adminNotificationService.send(new SendNotificationRequest("두 번째 알림", BODY, NotificationTargetType.EXTERNAL,
            "https://example.com/event"), admin);

        // when
        AdminNotificationBroadcastsResponse response = adminNotificationService.getBroadcasts(
            PageRequest.of(0, 15, Sort.by(Sort.Direction.DESC, "createdAt", "id")));

        // then
        assertAll(
            () -> assertThat(response.totalCount()).isEqualTo(2),
            () -> assertThat(response.broadcasts()).extracting(AdminNotificationBroadcastResponse::title)
                .containsExactly("두 번째 알림", "첫 번째 알림"),
            () -> assertThat(response.broadcasts().getFirst().targetType()).isEqualTo(NotificationTargetType.EXTERNAL),
            () -> assertThat(response.broadcasts().getFirst().link()).isEqualTo("https://example.com/event"),
            () -> assertThat(response.broadcasts().getFirst().createdCount()).isEqualTo(1),
            () -> assertThat(response.broadcasts().getFirst().adminName()).isEqualTo(admin.getUsername())
        );
    }
}
