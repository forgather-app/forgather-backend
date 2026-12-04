package com.forgather.domain.notification.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.List;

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
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.NotificationBroadcastCommandFixture;

/**
 * 기능 트랜잭션과 호스트 전원 알림 생성 트랜잭션의 분리를 검증한다.
 * 커밋 이후 동작을 봐야 하므로 테스트를 @Transactional로 감싸지 않고, TransactionTemplate으로 기능 트랜잭션을 연다.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = "/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class NotificationBroadcastRequestedEventListenerTest extends TestOnContainer {

    private static final Long NOTICE_ID = 7L;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private HostRepository hostRepository;

    private NotificationBroadcastRequestedEvent noticeEvent() {
        return new NotificationBroadcastRequestedEvent(
            NotificationBroadcastCommandFixture.createNoticeCommand(NOTICE_ID));
    }

    private long countNotifications() {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notification", Long.class);
        return count == null ? 0 : count;
    }

    private List<Long> notifiedHostIds() {
        return jdbcTemplate.queryForList("SELECT host_id FROM notification ORDER BY host_id", Long.class);
    }

    private boolean hostExists(Long hostId) {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM host WHERE id = ?", Long.class, hostId);
        return count != null && count == 1;
    }

    @DisplayName("기능 트랜잭션이 커밋된 뒤에만 호스트 전원에게 알림이 생성된다")
    @Test
    void createNotificationsAfterCommit() {
        // given
        Host first = hostRepository.save(HostFixture.createHost());
        Host second = hostRepository.save(HostFixture.createHost());

        // when
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(noticeEvent());
            assertThat(countNotifications()).isZero();
        });

        // then
        assertThat(notifiedHostIds()).containsExactly(first.getId(), second.getId());
    }

    @DisplayName("기능 트랜잭션이 롤백되면 호스트 전원 알림이 생성되지 않는다")
    @Test
    void doNotCreateNotificationsWhenRolledBack() {
        // given
        hostRepository.save(HostFixture.createHost());

        // when
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(noticeEvent());
            status.setRollbackOnly();
        });

        // then
        assertThat(countNotifications()).isZero();
    }

    @DisplayName("호스트 전원 알림 생성에 실패해도 예외가 전파되지 않고 기능 트랜잭션의 변경은 커밋된다")
    @Test
    void keepFeatureCommitWhenCreationFails() {
        // given
        hostRepository.save(HostFixture.createHost());
        NotificationBroadcastRequestedEvent invalidEvent = new NotificationBroadcastRequestedEvent(
            NotificationBroadcastCommandFixture.createInvalidTemplateCommand(NOTICE_ID));

        // when
        Long[] featureHostId = new Long[1];
        assertThatCode(() -> transactionTemplate.executeWithoutResult(status -> {
            featureHostId[0] = hostRepository.save(HostFixture.createHost()).getId();
            eventPublisher.publishEvent(invalidEvent);
        })).doesNotThrowAnyException();

        // then
        assertAll(
            () -> assertThat(hostExists(featureHostId[0])).isTrue(),
            () -> assertThat(countNotifications()).isZero()
        );
    }

    @DisplayName("같은 공지로 다시 요청하면 예외 없이 건너뛰어 호스트마다 알림이 한 건만 남는다")
    @Test
    void skipDuplicateRequest() {
        // given
        hostRepository.save(HostFixture.createHost());
        hostRepository.save(HostFixture.createHost());
        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(noticeEvent()));

        // when & then
        assertThatCode(() -> transactionTemplate.executeWithoutResult(
            status -> eventPublisher.publishEvent(noticeEvent())))
            .doesNotThrowAnyException();
        assertThat(countNotifications()).isEqualTo(2);
    }

    @DisplayName("트랜잭션 밖에서 발행하면 즉시 호스트 전원에게 알림이 생성된다")
    @Test
    void createNotificationsImmediatelyWithoutTransaction() {
        // given
        Host host = hostRepository.save(HostFixture.createHost());

        // when
        eventPublisher.publishEvent(noticeEvent());

        // then
        assertThat(notifiedHostIds()).containsExactly(host.getId());
    }
}
