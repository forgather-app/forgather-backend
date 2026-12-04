package com.forgather.domain.guestbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;

import com.forgather.container.TestOnContainer;
import com.forgather.domain.guestbook.dto.WriteGuestBookCardRequest;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.space.model.Space;
import com.forgather.domain.space.model.SpaceHost;
import com.forgather.domain.space.repository.SpaceHostRepository;
import com.forgather.domain.space.repository.SpaceRepository;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.SpaceFixture;

/**
 * 방명록 작성 트랜잭션이 커밋된 뒤 스페이스 호스트에게 알림이 만들어지는지 검증한다.
 * 커밋 이후 동작을 봐야 하므로 @Transactional 대신 cleanup.sql로 격리하고, 행은 SQL로 확인한다.
 * 사진 없는 요청만 써서 파일 저장소를 호출하지 않는다.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Sql(scripts = "/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class GuestBookServiceNotificationTest extends TestOnContainer {

    private static final String NICKNAME = "레오";
    private static final String MESSAGE = "전시 잘 봤어요! 다음 전시도 기대할게요.";

    @Autowired
    private GuestBookService guestBookService;

    @Autowired
    private SpaceRepository spaceRepository;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private SpaceHostRepository spaceHostRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Space space;
    private Host host;

    @BeforeEach
    void setUp() {
        space = spaceRepository.save(SpaceFixture.createSpaceWithCode("spacecode1"));
        host = hostRepository.save(HostFixture.createHost());
        spaceHostRepository.save(new SpaceHost(space, host));
    }

    private void writeCard(Space space, String message) {
        guestBookService.writeCard(space.getCode(), new WriteGuestBookCardRequest(NICKNAME, message, List.of()));
    }

    private long count(String table) {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return count == null ? 0 : count;
    }

    private List<Map<String, Object>> notificationRows() {
        return jdbcTemplate.queryForList("SELECT * FROM notification ORDER BY id");
    }

    @DisplayName("방명록을 작성하면 커밋 뒤 스페이스 호스트에게 닉네임 제목과 고정 문구 본문의 알림이 한 건 생성된다")
    @Test
    void createNotificationForSpaceHost() {
        // when
        writeCard(space, MESSAGE);

        // then
        List<Map<String, Object>> rows = notificationRows();
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.getFirst();
        assertAll(
            () -> assertThat(((Number)row.get("host_id")).longValue()).isEqualTo(host.getId()),
            () -> assertThat(row.get("type")).isEqualTo("GUEST_BOOK_CARD_WRITTEN"),
            () -> assertThat(row.get("title")).isEqualTo(NICKNAME + "님이 방명록을 남겼어요"),
            () -> assertThat(row.get("body")).isEqualTo("방명록에서 확인해 보세요"),
            () -> assertThat(row.get("target_type")).isEqualTo("GUEST_BOOK"),
            () -> assertThat(row.get("target_key")).isEqualTo(space.getCode()),
            () -> assertThat(row.get("dedupe_key")).isNull(),
            () -> assertThat(row.get("read_at")).isNull()
        );
    }

    @DisplayName("카드 메시지는 알림 제목과 본문 어디에도 담기지 않는다")
    @Test
    void doNotCopyMessageIntoNotification() {
        // when
        writeCard(space, MESSAGE);

        // then
        assertThat(notificationRows()).singleElement()
            .satisfies(row -> assertAll(
                () -> assertThat((String)row.get("title")).doesNotContain(MESSAGE),
                () -> assertThat((String)row.get("body")).doesNotContain(MESSAGE)
            ));
    }

    @DisplayName("스페이스 호스트가 탈퇴했으면 방명록 작성은 성공하고 알림은 생성되지 않는다")
    @Test
    void doNotCreateNotificationWhenHostWithdrew() {
        // given
        jdbcTemplate.update("UPDATE host SET deleted_at = NOW() WHERE id = ?", host.getId());

        // when
        writeCard(space, MESSAGE);

        // then
        assertAll(
            () -> assertThat(count("guest_book_card")).isEqualTo(1),
            () -> assertThat(count("notification")).isZero()
        );
    }

    @DisplayName("방명록 작성 트랜잭션이 롤백되면 카드와 알림 모두 생성되지 않는다")
    @Test
    void doNotCreateNotificationWhenWritingRolledBack() {
        // when
        transactionTemplate.executeWithoutResult(status -> {
            writeCard(space, MESSAGE);
            status.setRollbackOnly();
        });

        // then
        assertAll(
            () -> assertThat(count("guest_book_card")).isZero(),
            () -> assertThat(count("notification")).isZero()
        );
    }

    @DisplayName("다른 스페이스의 호스트에게는 알림이 생성되지 않는다")
    @Test
    void doNotNotifyOtherSpaceHost() {
        // given
        Space otherSpace = spaceRepository.save(SpaceFixture.createSpaceWithCode("spacecode2"));
        Host otherHost = hostRepository.save(HostFixture.createHost());
        spaceHostRepository.save(new SpaceHost(otherSpace, otherHost));

        // when
        writeCard(space, MESSAGE);

        // then
        assertThat(jdbcTemplate.queryForList("SELECT host_id FROM notification", Long.class))
            .containsExactly(host.getId());
    }

    /**
     * 호스트 조회는 스페이스당 호스트 1명을 전제한 단건 조회라, 호스트가 2명이면 조회가 예외를 던진다.
     * 조회가 작성 트랜잭션 안에 있으면 작성이 롤백된다. 커밋 뒤 리스너에서 조회하므로 작성은 성공해야 한다.
     */
    @DisplayName("알림을 위한 호스트 조회가 실패해도 방명록 작성은 성공한다")
    @Test
    void keepWritingWhenHostLookupFails() {
        // given
        Host secondHost = hostRepository.save(HostFixture.createHost());
        spaceHostRepository.save(new SpaceHost(space, secondHost));

        // when & then
        assertThatCode(() -> writeCard(space, MESSAGE)).doesNotThrowAnyException();
        assertAll(
            () -> assertThat(count("guest_book_card")).isEqualTo(1),
            () -> assertThat(count("notification")).isZero()
        );
    }

    /**
     * 템플릿 시드는 cleanup.sql이 복구하지 않으므로, 바꾼 템플릿은 finally에서 되돌린다.
     */
    @DisplayName("알림 생성에 실패해도 방명록 작성은 성공한다")
    @Test
    void keepWritingWhenNotificationCreationFails() {
        // given
        jdbcTemplate.update("UPDATE notification_template SET body_template = ? WHERE type = ?",
            "{unknown}", "GUEST_BOOK_CARD_WRITTEN");

        try {
            // when & then
            assertThatCode(() -> writeCard(space, MESSAGE)).doesNotThrowAnyException();
            assertAll(
                () -> assertThat(count("guest_book_card")).isEqualTo(1),
                () -> assertThat(count("notification")).isZero()
            );
        } finally {
            jdbcTemplate.update("UPDATE notification_template SET body_template = ? WHERE type = ?",
                "방명록에서 확인해 보세요", "GUEST_BOOK_CARD_WRITTEN");
        }
    }
}
