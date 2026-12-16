package com.forgather.domain.guestbook.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.List;
import java.util.Map;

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
import com.forgather.domain.space.model.Space;
import com.forgather.domain.space.model.SpaceHost;
import com.forgather.domain.space.repository.SpaceHostRepository;
import com.forgather.domain.space.repository.SpaceRepository;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.SpaceFixture;

/**
 * 방명록 작성 이벤트를 받은 리스너가 커밋 뒤 별도 트랜잭션에서 호스트를 조회해 알림을 만드는지 검증한다.
 * 커밋 이후 동작을 봐야 하므로 @Transactional 대신 cleanup.sql로 격리하고, 행은 SQL로 확인한다.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = "/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class GuestBookCardWrittenNotificationListenerTest extends TestOnContainer {

    private static final Long GUEST_BOOK_CARD_ID = 1L;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SpaceRepository spaceRepository;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private SpaceHostRepository spaceHostRepository;

    private GuestBookCardWrittenEvent writtenEvent(Space space) {
        return new GuestBookCardWrittenEvent(space.getId(), space.getCode(), GUEST_BOOK_CARD_ID, "레오");
    }

    private List<Map<String, Object>> notificationRows() {
        return jdbcTemplate.queryForList("SELECT * FROM notification ORDER BY id");
    }

    @DisplayName("트랜잭션이 커밋되면 이벤트의 스페이스 id로 호스트를 조회해 알림을 한 건 만든다")
    @Test
    void createNotificationAfterCommit() {
        // given
        Space space = spaceRepository.save(SpaceFixture.createSpaceWithCode("spacecode1"));
        Host host = hostRepository.save(HostFixture.createHost());
        spaceHostRepository.save(new SpaceHost(space, host));

        // when
        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(writtenEvent(space)));

        // then
        assertThat(notificationRows()).singleElement().satisfies(row -> assertAll(
            () -> assertThat(((Number)row.get("host_id")).longValue()).isEqualTo(host.getId()),
            () -> assertThat(row.get("title")).isEqualTo("레오님이 방명록을 남겼어요"),
            () -> assertThat(row.get("target_type")).isEqualTo("GUEST_BOOK"),
            () -> assertThat(row.get("target_key")).isEqualTo("spacecode1")
        ));
    }

    @DisplayName("트랜잭션이 롤백되면 알림을 만들지 않는다")
    @Test
    void doNotCreateNotificationWhenRolledBack() {
        // given
        Space space = spaceRepository.save(SpaceFixture.createSpaceWithCode("spacecode1"));
        Host host = hostRepository.save(HostFixture.createHost());
        spaceHostRepository.save(new SpaceHost(space, host));

        // when
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(writtenEvent(space));
            status.setRollbackOnly();
        });

        // then
        assertThat(notificationRows()).isEmpty();
    }

    @DisplayName("스페이스에 호스트가 없으면 예외 없이 알림을 만들지 않는다")
    @Test
    void doNotCreateNotificationWithoutHost() {
        // given
        Space space = spaceRepository.save(SpaceFixture.createSpaceWithCode("spacecode1"));

        // when & then
        assertThatCode(() -> eventPublisher.publishEvent(writtenEvent(space))).doesNotThrowAnyException();
        assertThat(notificationRows()).isEmpty();
    }

    /**
     * 이벤트는 값을 검증하지 않는다. 값이 잘못돼도 실패는 리스너 안에서 끝나야 한다.
     */
    @DisplayName("이벤트 값이 비어 있어도 리스너는 예외를 밖으로 던지지 않는다")
    @Test
    void swallowFailureCausedByInvalidEvent() {
        // given
        Space space = spaceRepository.save(SpaceFixture.createSpaceWithCode("spacecode1"));
        Host host = hostRepository.save(HostFixture.createHost());
        spaceHostRepository.save(new SpaceHost(space, host));

        // when & then
        assertThatCode(() -> eventPublisher.publishEvent(
            new GuestBookCardWrittenEvent(space.getId(), null, null, null))).doesNotThrowAnyException();
        assertThat(notificationRows()).isEmpty();
    }
}
