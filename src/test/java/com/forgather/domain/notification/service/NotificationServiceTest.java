package com.forgather.domain.notification.service;

import static com.forgather.fixture.ConstraintViolationFixture.foreignKeyViolation;
import static com.forgather.fixture.ConstraintViolationFixture.uniqueViolation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.forgather.container.TestOnContainer;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.notification.dto.NotificationResponse;
import com.forgather.domain.notification.dto.NotificationsResponse;
import com.forgather.domain.notification.model.Notification;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.repository.NotificationRepository;
import com.forgather.domain.notification.repository.NotificationSettingRepository;
import com.forgather.domain.notification.repository.jpa.NotificationJpaRepository;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.NotificationBroadcastCommandFixture;
import com.forgather.fixture.NotificationFixture;
import com.forgather.fixture.NotificationSettingFixture;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;
import com.forgather.global.exception.ConflictException;
import com.forgather.global.exception.NotFoundException;

import jakarta.persistence.EntityManager;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Transactional
class NotificationServiceTest extends TestOnContainer {

    private static final Long NOTICE_ID = 7L;
    private static final Long BROADCAST_ID = 7L;

    private final NotificationService notificationService;
    private final NotificationRenderer notificationRenderer;
    private final NotificationJpaRepository notificationJpaRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationSettingRepository notificationSettingRepository;
    private final HostRepository hostRepository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public NotificationServiceTest(
        NotificationService notificationService,
        NotificationRenderer notificationRenderer,
        NotificationJpaRepository notificationJpaRepository,
        NotificationRepository notificationRepository,
        NotificationSettingRepository notificationSettingRepository,
        HostRepository hostRepository,
        EntityManager entityManager,
        JdbcTemplate jdbcTemplate
    ) {
        this.notificationService = notificationService;
        this.notificationRenderer = notificationRenderer;
        this.notificationJpaRepository = notificationJpaRepository;
        this.notificationRepository = notificationRepository;
        this.notificationSettingRepository = notificationSettingRepository;
        this.hostRepository = hostRepository;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
    }

    private Host saveHost() {
        return hostRepository.save(HostFixture.createHost());
    }

    private Notification saveNotification(Host host) {
        return notificationRepository.save(NotificationFixture.createNotificationWithHost(host));
    }

    /**
     * created_at은 초 단위라 한 테스트에서 저장한 알림은 대부분 같은 값을 가진다. 정렬 검증을 위해 SQL로 직접 바꾼다.
     * 테스트 트랜잭션의 연결을 공유하므로 먼저 flush한다.
     */
    private void updateCreatedAt(Notification notification, LocalDateTime createdAt) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE notification SET created_at = ? WHERE id = ?", createdAt, notification.getId());
    }

    private void updateReadAt(Notification notification, LocalDateTime readAt) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE notification SET read_at = ? WHERE id = ?", readAt, notification.getId());
    }

    /**
     * 변경 감지 결과는 flush 전까지 DB에 반영되지 않으므로, 호출하는 쪽에서 flush한 뒤 SQL로 확인한다.
     */
    private LocalDateTime readAtOf(Notification notification) {
        return jdbcTemplate.queryForObject(
            "SELECT read_at FROM notification WHERE id = ?", LocalDateTime.class, notification.getId());
    }

    private LocalDateTime updatedAtOf(Notification notification) {
        return jdbcTemplate.queryForObject(
            "SELECT updated_at FROM notification WHERE id = ?", LocalDateTime.class, notification.getId());
    }

    private LocalDateTime deletedAtOf(Notification notification) {
        return jdbcTemplate.queryForObject(
            "SELECT deleted_at FROM notification WHERE id = ?", LocalDateTime.class, notification.getId());
    }

    private Host saveWithdrawnHost() {
        Host host = HostFixture.createHost();
        host.delete();
        return hostRepository.save(host);
    }

    /**
     * 호스트 전원 알림은 네이티브 INSERT라 영속성 컨텍스트에 없으므로 SQL로 확인한다.
     */
    private List<Map<String, Object>> notificationRowsOfType(NotificationType type) {
        return jdbcTemplate.queryForList("SELECT * FROM notification WHERE type = ? ORDER BY host_id", type.name());
    }

    private List<Long> notifiedHostIds(NotificationType type) {
        return jdbcTemplate.queryForList(
            "SELECT host_id FROM notification WHERE type = ? ORDER BY host_id", Long.class, type.name());
    }

    @DisplayName("알림을 생성하면 DB 템플릿으로 렌더링한 제목과 본문이 저장된다")
    @Test
    void createRendersTitleAndBody() {
        // given
        Host host = hostRepository.save(HostFixture.createHost());
        NotificationCommand command = NotificationFixture.createCommandWithHost(host);

        // when
        Notification created = notificationService.create(command);

        // then
        entityManager.flush();
        entityManager.clear();
        Notification saved = notificationJpaRepository.findById(created.getId()).orElseThrow();
        assertAll(
            () -> assertThat(saved.getHost().getId()).isEqualTo(host.getId()),
            () -> assertThat(saved.getType()).isEqualTo(NotificationType.GUEST_BOOK_CARD_WRITTEN),
            () -> assertThat(saved.getTitle()).isEqualTo(NotificationFixture.GUEST_BOOK_TITLE),
            () -> assertThat(saved.getBody()).isEqualTo(NotificationFixture.GUEST_BOOK_BODY),
            () -> assertThat(saved.getTargetType()).isEqualTo(NotificationTargetType.GUEST_BOOK),
            () -> assertThat(saved.getTargetKey()).isEqualTo(NotificationFixture.SPACE_CODE),
            () -> assertThat(saved.getDedupeKey()).isNull(),
            () -> assertThat(saved.getReadAt()).isNull(),
            () -> assertThat(saved.getSentAt()).isNull(),
            () -> assertThat(saved.getDeletedAt()).isNull()
        );
    }

    @DisplayName("dedupeKey가 있는 알림은 저장 후 같은 키로 다시 조회된다")
    @Test
    void createWithDedupeKey() {
        // given
        Host host = hostRepository.save(HostFixture.createHost());
        NotificationCommand command =
            NotificationFixture.createCommandWithHostAndDedupeKey(host, "digest:abc:2026-10-25");

        // when
        Notification created = notificationService.create(command);

        // then
        assertAll(
            () -> assertThat(created.getId()).isNotNull(),
            () -> assertThat(created.getDedupeKey()).isEqualTo("digest:abc:2026-10-25"),
            () -> assertThat(notificationJpaRepository.existsByDedupeKey("digest:abc:2026-10-25")).isTrue()
        );
    }

    @DisplayName("같은 dedupeKey로 알림을 다시 생성하면 409 충돌 예외가 발생한다")
    @Test
    void rejectDuplicateDedupeKey() {
        // given
        Host host = hostRepository.save(HostFixture.createHost());
        String dedupeKey = "digest:abc:2026-10-25";
        notificationService.create(NotificationFixture.createCommandWithHostAndDedupeKey(host, dedupeKey));

        // when & then
        assertThatThrownBy(() -> notificationService.create(
            NotificationFixture.createCommandWithHostAndDedupeKey(host, dedupeKey)))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining(dedupeKey);
    }

    @DisplayName("dedupeKey가 null인 알림은 같은 내용으로 여러 번 생성할 수 있다")
    @Test
    void allowDuplicateWithoutDedupeKey() {
        // given
        Host host = hostRepository.save(HostFixture.createHost());

        // when
        Notification first = notificationService.create(NotificationFixture.createCommandWithHost(host));
        Notification second = notificationService.create(NotificationFixture.createCommandWithHost(host));

        // then
        entityManager.flush();
        assertAll(
            () -> assertThat(first.getId()).isNotEqualTo(second.getId()),
            () -> assertThat(notificationJpaRepository.count()).isEqualTo(2)
        );
    }

    @DisplayName("템플릿 변수가 선언과 다르면 알림을 생성할 수 없다")
    @Test
    void rejectMismatchedVariables() {
        // given
        Host host = hostRepository.save(HostFixture.createHost());
        NotificationCommand command = NotificationFixture.createInvalidTemplateCommandWithHost(host);

        // when & then
        assertThatThrownBy(() -> notificationService.create(command))
            .isInstanceOfSatisfying(BaseException.class, exception ->
                assertThat(exception.getStatusCode()).isEqualTo(500))
            .hasMessageContaining("알림 템플릿 변수가 선언과 다릅니다.");
        assertThat(notificationJpaRepository.count()).isZero();
    }

    @DisplayName("생성 요청이 null이면 알림을 생성할 수 없다")
    @Test
    void rejectNullCommand() {
        // when & then
        assertThatThrownBy(() -> notificationService.create(null))
            .isInstanceOf(BaseNullPointerException.class);
    }

    /**
     * 선조회를 통과한 두 트랜잭션이 동시에 INSERT하는 경합은 단일 트랜잭션 테스트로 재현할 수 없어
     * 리포지토리를 대체해 UNIQUE 위반 경로만 검증한다.
     */
    @DisplayName("선조회 이후 동시 생성으로 UNIQUE 위반이 나면 409 충돌 예외로 변환한다")
    @Test
    void translateUniqueViolationToConflict() {
        // given
        NotificationRepository repository = Mockito.mock(NotificationRepository.class);
        Mockito.when(repository.existsByDedupeKey(anyString())).thenReturn(false);
        Mockito.when(repository.saveAndFlush(any()))
            .thenThrow(uniqueViolation("notification." + Notification.UK_DEDUPE_KEY));
        NotificationService service = new NotificationService(repository, notificationRenderer);
        NotificationCommand command =
            NotificationFixture.createCommandWithHostAndDedupeKey(HostFixture.createHostWithId(1L), "race-key");

        // when & then
        assertThatThrownBy(() -> service.create(command))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("race-key")
            .hasCauseInstanceOf(DataIntegrityViolationException.class);
    }

    @DisplayName("dedupe_key가 아닌 제약 위반은 409로 바꾸지 않고 원본 예외를 그대로 전파한다")
    @Test
    void propagateOtherConstraintViolation() {
        // given
        NotificationRepository repository = Mockito.mock(NotificationRepository.class);
        Mockito.when(repository.existsByDedupeKey(anyString())).thenReturn(false);
        DataIntegrityViolationException violation = foreignKeyViolation("notification.FK_host_TO_notification");
        Mockito.when(repository.saveAndFlush(any())).thenThrow(violation);
        NotificationService service = new NotificationService(repository, notificationRenderer);
        NotificationCommand command =
            NotificationFixture.createCommandWithHostAndDedupeKey(HostFixture.createHostWithId(1L), "race-key");

        // when & then
        assertThatThrownBy(() -> service.create(command)).isSameAs(violation);
    }

    /**
     * 동시 실행 경합은 단일 트랜잭션 테스트로 재현할 수 없어 리포지토리를 대체해 예외 변환 경로만 검증한다.
     */
    @DisplayName("호스트 전원 알림이 동시 생성으로 dedupe_key UNIQUE 위반이 나면 409 충돌 예외로 변환한다")
    @Test
    void translateBroadcastUniqueViolationToConflict() {
        // given
        NotificationRepository repository = Mockito.mock(NotificationRepository.class);
        Mockito.when(repository.insertForAllActiveHosts(any(), any(), any(), any(), any(), any(), any()))
            .thenThrow(uniqueViolation("notification." + Notification.UK_DEDUPE_KEY));
        NotificationService service = new NotificationService(repository, notificationRenderer);

        // when & then
        assertThatThrownBy(() -> service.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID)))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("BROADCAST:7:")
            .hasCauseInstanceOf(DataIntegrityViolationException.class);
    }

    @DisplayName("호스트 전원 알림이 데드락이나 락 대기 초과로 실패하면 409 충돌 예외로 변환한다")
    @Test
    void translateBroadcastLockFailureToConflict() {
        // given
        NotificationRepository repository = Mockito.mock(NotificationRepository.class);
        Mockito.when(repository.insertForAllActiveHosts(any(), any(), any(), any(), any(), any(), any()))
            .thenThrow(new CannotAcquireLockException("Deadlock found when trying to get lock"));
        NotificationService service = new NotificationService(repository, notificationRenderer);

        // when & then
        assertThatThrownBy(() -> service.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID)))
            .isInstanceOf(ConflictException.class)
            .hasCauseInstanceOf(CannotAcquireLockException.class);
    }

    @DisplayName("호스트 전원 알림에서 dedupe_key가 아닌 제약 위반은 409로 바꾸지 않고 원본 예외를 그대로 전파한다")
    @Test
    void propagateOtherConstraintViolationOfBroadcast() {
        // given
        NotificationRepository repository = Mockito.mock(NotificationRepository.class);
        DataIntegrityViolationException violation = foreignKeyViolation("notification.FK_host_TO_notification");
        Mockito.when(repository.insertForAllActiveHosts(any(), any(), any(), any(), any(), any(), any()))
            .thenThrow(violation);
        NotificationService service = new NotificationService(repository, notificationRenderer);

        // when & then
        assertThatThrownBy(() -> service.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID)))
            .isSameAs(violation);
    }

    @DisplayName("알림함 목록은 요청 정렬과 관계없이 생성일 내림차순으로 조회된다")
    @Test
    void getNotificationsOrderedByCreatedAtDesc() {
        // given
        Host host = saveHost();
        Notification oldest = saveNotification(host);
        Notification newest = saveNotification(host);
        Notification middle = saveNotification(host);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        updateCreatedAt(oldest, now.minusDays(3));
        updateCreatedAt(newest, now.minusDays(1));
        updateCreatedAt(middle, now.minusDays(2));
        entityManager.clear();

        // when
        NotificationsResponse response = notificationService.getNotifications(
            host, PageRequest.of(0, 15, Sort.by(Sort.Direction.ASC, "id")));

        // then
        assertThat(response.notifications())
            .extracting(NotificationResponse::id)
            .containsExactly(newest.getId(), middle.getId(), oldest.getId());
    }

    @DisplayName("생성일이 같은 알림은 id 내림차순으로 조회된다")
    @Test
    void getNotificationsOrderedByIdDescWhenCreatedAtTies() {
        // given
        Host host = saveHost();
        Notification first = saveNotification(host);
        Notification second = saveNotification(host);
        LocalDateTime sameTime = LocalDateTime.now().minusHours(1).withNano(0);
        updateCreatedAt(first, sameTime);
        updateCreatedAt(second, sameTime);
        entityManager.clear();

        // when
        NotificationsResponse response = notificationService.getNotifications(host, PageRequest.of(0, 15));

        // then
        assertThat(response.notifications())
            .extracting(NotificationResponse::id)
            .containsExactly(second.getId(), first.getId());
    }

    @DisplayName("알림함 목록에는 삭제된 알림과 다른 호스트의 알림이 포함되지 않는다")
    @Test
    void getNotificationsExcludesDeletedAndOtherHosts() {
        // given
        Host host = saveHost();
        Host otherHost = saveHost();
        Notification visible = saveNotification(host);
        notificationRepository.save(NotificationFixture.createDeletedNotificationWithHost(host));
        saveNotification(otherHost);

        // when
        NotificationsResponse response = notificationService.getNotifications(host, PageRequest.of(0, 15));

        // then
        assertAll(
            () -> assertThat(response.notifications())
                .extracting(NotificationResponse::id)
                .containsExactly(visible.getId()),
            () -> assertThat(response.totalCount()).isEqualTo(1)
        );
    }

    @DisplayName("알림함 목록은 요청한 페이지 크기로 나누고 1부터 시작하는 페이지 정보를 돌려준다")
    @Test
    void getNotificationsWithPageInfo() {
        // given
        Host host = saveHost();
        for (int i = 0; i < 5; i++) {
            saveNotification(host);
        }

        // when
        NotificationsResponse response = notificationService.getNotifications(host, PageRequest.of(1, 2));

        // then
        assertAll(
            () -> assertThat(response.notifications()).hasSize(2),
            () -> assertThat(response.currentPage()).isEqualTo(2),
            () -> assertThat(response.pageSize()).isEqualTo(2),
            () -> assertThat(response.totalCount()).isEqualTo(5),
            () -> assertThat(response.totalPages()).isEqualTo(3)
        );
    }

    @DisplayName("읽지 않은 알림 개수에는 읽은 알림, 삭제된 알림, 다른 호스트의 알림이 포함되지 않는다")
    @Test
    void countUnreadExcludesReadDeletedAndOtherHosts() {
        // given
        Host host = saveHost();
        Host otherHost = saveHost();
        saveNotification(host);
        saveNotification(host);
        notificationRepository.save(NotificationFixture.createReadNotificationWithHost(host));
        notificationRepository.save(NotificationFixture.createDeletedNotificationWithHost(host));
        saveNotification(otherHost);

        // when
        long unreadCount = notificationService.countUnread(host).unreadCount();

        // then
        assertThat(unreadCount).isEqualTo(2);
    }

    @DisplayName("알림을 읽음 처리하면 그 알림에만 읽음 시각이 기록되고 같은 호스트의 다른 알림은 미읽음으로 남는다")
    @Test
    void readMarksOnlyTargetNotification() {
        // given
        Host host = saveHost();
        Notification target = saveNotification(host);
        Notification other = saveNotification(host);

        // when
        notificationService.read(host, target.getId());
        entityManager.flush();

        // then
        assertAll(
            () -> assertThat(readAtOf(target)).isNotNull(),
            () -> assertThat(readAtOf(other)).isNull(),
            () -> assertThat(notificationService.countUnread(host).unreadCount()).isEqualTo(1)
        );
    }

    @DisplayName("이미 읽은 알림을 다시 읽음 처리하면 처음 읽은 시각을 유지한다")
    @Test
    void readKeepsFirstReadAt() {
        // given
        Host host = saveHost();
        Notification alreadyRead =
            notificationRepository.save(NotificationFixture.createReadNotificationWithHost(host));
        LocalDateTime previousReadAt = LocalDateTime.now().minusDays(1).withNano(0);
        updateReadAt(alreadyRead, previousReadAt);
        entityManager.clear();

        // when
        notificationService.read(host, alreadyRead.getId());
        entityManager.flush();

        // then
        assertThat(readAtOf(alreadyRead)).isEqualTo(previousReadAt);
    }

    @DisplayName("다른 호스트의 알림을 읽음 처리하면 예외가 발생하고 그 알림은 미읽음으로 남는다")
    @Test
    void readOtherHostNotification() {
        // given
        Host host = saveHost();
        Host otherHost = saveHost();
        Notification otherHostNotification = saveNotification(otherHost);

        // when & then
        assertThatThrownBy(() -> notificationService.read(host, otherHostNotification.getId()))
            .isInstanceOf(NotFoundException.class);
        entityManager.flush();
        assertThat(readAtOf(otherHostNotification)).isNull();
    }

    @DisplayName("삭제된 알림을 읽음 처리하면 예외가 발생한다")
    @Test
    void readDeletedNotification() {
        // given
        Host host = saveHost();
        Notification deleted =
            notificationRepository.save(NotificationFixture.createDeletedNotificationWithHost(host));

        // when & then
        assertThatThrownBy(() -> notificationService.read(host, deleted.getId()))
            .isInstanceOf(NotFoundException.class);
        entityManager.flush();
        assertThat(readAtOf(deleted)).isNull();
    }

    @DisplayName("존재하지 않는 알림을 읽음 처리하면 예외가 발생한다")
    @Test
    void readNotExistingNotification() {
        // given
        Host host = saveHost();
        Long notExistingId = saveNotification(host).getId() + 1000;

        // when & then
        assertThatThrownBy(() -> notificationService.read(host, notExistingId))
            .isInstanceOf(NotFoundException.class);
    }

    @DisplayName("알림 id 없이 읽음 처리하면 예외가 발생한다")
    @Test
    void readWithNullId() {
        // given
        Host host = saveHost();

        // when & then
        assertThatThrownBy(() -> notificationService.read(host, null))
            .isInstanceOf(BaseNullPointerException.class);
    }

    @DisplayName("호스트 전원 알림은 탈퇴하지 않은 호스트마다 한 건씩 요청에 담긴 제목·본문 그대로 만들어진다")
    @Test
    void createForAllActiveHosts() {
        // given
        Host first = saveHost();
        Host second = saveHost();
        Host third = saveHost();

        // when
        int created = notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID));

        // then
        List<Map<String, Object>> rows = notificationRowsOfType(NotificationType.ADMIN_MESSAGE);
        assertAll(
            () -> assertThat(created).isEqualTo(3),
            () -> assertThat(rows).extracting(row -> ((Number)row.get("host_id")).longValue())
                .containsExactly(first.getId(), second.getId(), third.getId()),
            () -> assertThat(rows).allSatisfy(row -> assertAll(
                () -> assertThat(row.get("title")).isEqualTo(NotificationBroadcastCommandFixture.NOTIFICATION_TITLE),
                () -> assertThat(row.get("body")).isEqualTo(NotificationBroadcastCommandFixture.NOTIFICATION_BODY),
                () -> assertThat(row.get("target_type")).isEqualTo("NOTICE"),
                () -> assertThat(row.get("target_key")).isNull(),
                () -> assertThat(row.get("link")).isEqualTo(NotificationBroadcastCommandFixture.NOTIFICATION_LINK),
                () -> assertThat(row.get("dedupe_key")).isEqualTo("BROADCAST:7:" + row.get("host_id")),
                () -> assertThat(row.get("read_at")).isNull(),
                () -> assertThat(row.get("sent_at")).isNull(),
                () -> assertThat(row.get("deleted_at")).isNull(),
                () -> assertThat(row.get("created_at")).isNotNull(),
                () -> assertThat(row.get("updated_at")).isEqualTo(row.get("created_at"))
            ))
        );
    }

    @DisplayName("호스트 전원 알림은 탈퇴한 호스트를 제외하고 푸시 설정을 끈 호스트에게는 만든다")
    @Test
    void createForAllActiveHostsExcludesWithdrawnAndIncludesPushDisabled() {
        // given
        Host active = saveHost();
        Host pushDisabled = saveHost();
        notificationSettingRepository.save(NotificationSettingFixture.createDisabled(pushDisabled));
        saveWithdrawnHost();

        // when
        int created = notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID));

        // then
        assertAll(
            () -> assertThat(created).isEqualTo(2),
            () -> assertThat(notifiedHostIds(NotificationType.ADMIN_MESSAGE))
                .containsExactly(active.getId(), pushDisabled.getId())
        );
    }

    @DisplayName("같은 호스트 전원 알림을 다시 실행하면 이미 받은 호스트는 건너뛰고 새 호스트에게만 만든다")
    @Test
    void createForAllActiveHostsSkipsExistingDedupeKeys() {
        // given
        Host existing = saveHost();
        notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID));
        Host joinedLater = saveHost();

        // when
        int created = notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID));

        // then
        assertAll(
            () -> assertThat(created).isEqualTo(1),
            () -> assertThat(notifiedHostIds(NotificationType.ADMIN_MESSAGE))
                .containsExactly(existing.getId(), joinedLater.getId())
        );
    }

    @DisplayName("다른 발송의 호스트 전원 알림은 중복 방지 키가 달라 같은 호스트에게도 만들어진다")
    @Test
    void createForAllActiveHostsForAnotherBroadcast() {
        // given
        saveHost();
        notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID));

        // when
        int created = notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID + 1));

        // then
        assertAll(
            () -> assertThat(created).isEqualTo(1),
            () -> assertThat(notificationRowsOfType(NotificationType.ADMIN_MESSAGE)).hasSize(2)
        );
    }

    @DisplayName("탈퇴하지 않은 호스트가 없으면 호스트 전원 알림은 만들어지지 않는다")
    @Test
    void createForAllActiveHostsWithoutActiveHost() {
        // given
        saveWithdrawnHost();

        // when
        int created = notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID));

        // then
        assertAll(
            () -> assertThat(created).isZero(),
            () -> assertThat(notificationRowsOfType(NotificationType.ADMIN_MESSAGE)).isEmpty()
        );
    }

    @DisplayName("분류와 링크가 없는 호스트 전원 알림은 분류·대상 키·링크 컬럼을 비워 저장한다")
    @Test
    void createForAllActiveHostsWithoutTargetTypeAndLink() {
        // given
        saveHost();

        // when
        notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommandWithoutTargetTypeAndLink(BROADCAST_ID));

        // then
        Map<String, Object> row = notificationRowsOfType(NotificationType.ADMIN_MESSAGE).getFirst();
        assertAll(
            () -> assertThat(row.get("target_type")).isNull(),
            () -> assertThat(row.get("target_key")).isNull(),
            () -> assertThat(row.get("link")).isNull()
        );
    }

    @DisplayName("호스트 전원 알림의 제목이 공백만이면 아무에게도 만들지 않고 예외를 던진다")
    @Test
    void createForAllActiveHostsWithBlankTitle() {
        // given
        saveHost();

        // when & then
        assertThatThrownBy(() -> notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommand(BROADCAST_ID, "   ", "본문")))
            .isInstanceOfSatisfying(BaseException.class, exception ->
                assertThat(exception.getStatusCode()).isEqualTo(500))
            .hasMessageContaining("알림 제목은 공백만 입력할 수 없습니다.");
        assertThat(notificationRowsOfType(NotificationType.ADMIN_MESSAGE)).isEmpty();
    }

    @DisplayName("호스트 전원 알림의 링크가 공백만이면 아무에게도 만들지 않고 예외를 던진다")
    @Test
    void createForAllActiveHostsWithBlankLink() {
        // given
        saveHost();

        // when & then
        assertThatThrownBy(() -> notificationService.createForAllActiveHosts(
            NotificationBroadcastCommandFixture.createAdminCommandWithLink(BROADCAST_ID, "   ")))
            .isInstanceOfSatisfying(BaseException.class, exception ->
                assertThat(exception.getStatusCode()).isEqualTo(500))
            .hasMessageContaining("알림 링크는 공백만 입력할 수 없습니다.");
        assertThat(notificationRowsOfType(NotificationType.ADMIN_MESSAGE)).isEmpty();
    }

    @DisplayName("호스트 전원 알림 생성 요청이 null이면 예외를 던진다")
    @Test
    void createForAllActiveHostsWithNullCommand() {
        // when & then
        assertThatThrownBy(() -> notificationService.createForAllActiveHosts(null))
            .isInstanceOf(BaseNullPointerException.class)
            .hasMessageContaining("호스트 전원 알림 생성 요청은 null일 수 없습니다.");
    }

    @DisplayName("대상 알림 삭제는 같은 종류·대상의 알림만 삭제 시각과 수정 시각을 갱신한다")
    @Test
    void deleteAllByTargetDeletesOnlyMatchingNotifications() {
        // given
        Host first = saveHost();
        Host second = saveHost();
        Host third = saveHost();
        Notification firstNotice =
            notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(first, NOTICE_ID));
        Notification secondNotice =
            notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(second, NOTICE_ID));
        Notification otherNotice =
            notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(first, NOTICE_ID + 1));
        Notification guestBook = saveNotification(first);
        Notification alreadyDeleted = NotificationFixture.createNoticeNotificationWithHost(third, NOTICE_ID);
        alreadyDeleted.delete();
        notificationRepository.save(alreadyDeleted);
        entityManager.flush();
        LocalDateTime previousDeletedAt = LocalDateTime.now().minusDays(1).withNano(0);
        jdbcTemplate.update("UPDATE notification SET deleted_at = ? WHERE id = ?", previousDeletedAt,
            alreadyDeleted.getId());

        // when
        int deleted = notificationService.deleteAllByTarget(
            NotificationType.NOTICE_PUBLISHED, NotificationTarget.notice(NOTICE_ID));

        // then
        assertAll(
            () -> assertThat(deleted).isEqualTo(2),
            () -> assertThat(deletedAtOf(firstNotice)).isNotNull(),
            () -> assertThat(deletedAtOf(secondNotice)).isNotNull(),
            () -> assertThat(updatedAtOf(firstNotice)).isEqualTo(deletedAtOf(firstNotice)),
            () -> assertThat(deletedAtOf(otherNotice)).isNull(),
            () -> assertThat(deletedAtOf(guestBook)).isNull(),
            () -> assertThat(deletedAtOf(alreadyDeleted)).isEqualTo(previousDeletedAt)
        );
    }

    @DisplayName("삭제된 대상 알림은 알림함 목록과 미읽음 개수에서 빠진다")
    @Test
    void deleteAllByTargetHidesFromInbox() {
        // given
        Host host = saveHost();
        notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(host, NOTICE_ID));
        Notification guestBook = saveNotification(host);

        // when
        notificationService.deleteAllByTarget(NotificationType.NOTICE_PUBLISHED, NotificationTarget.notice(NOTICE_ID));

        // then
        entityManager.clear();
        assertAll(
            () -> assertThat(notificationService.getNotifications(host, PageRequest.of(0, 15)).notifications())
                .extracting(NotificationResponse::id)
                .containsExactly(guestBook.getId()),
            () -> assertThat(notificationService.countUnread(host).unreadCount()).isEqualTo(1)
        );
    }

    @DisplayName("대상 알림 삭제를 다시 호출하면 삭제되는 알림이 없다")
    @Test
    void deleteAllByTargetIsIdempotent() {
        // given
        Host host = saveHost();
        notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(host, NOTICE_ID));
        notificationService.deleteAllByTarget(NotificationType.NOTICE_PUBLISHED, NotificationTarget.notice(NOTICE_ID));

        // when
        int deleted = notificationService.deleteAllByTarget(
            NotificationType.NOTICE_PUBLISHED, NotificationTarget.notice(NOTICE_ID));

        // then
        assertThat(deleted).isZero();
    }

    @DisplayName("대상 알림 삭제의 종류나 대상이 null이면 예외를 던진다")
    @Test
    void deleteAllByTargetWithNullArguments() {
        // when & then
        assertAll(
            () -> assertThatThrownBy(() -> notificationService.deleteAllByTarget(null, NotificationTarget.notice(7L)))
                .isInstanceOf(BaseNullPointerException.class)
                .hasMessageContaining("알림 종류는 null일 수 없습니다."),
            () -> assertThatThrownBy(
                () -> notificationService.deleteAllByTarget(NotificationType.NOTICE_PUBLISHED, null))
                .isInstanceOf(BaseNullPointerException.class)
                .hasMessageContaining("알림 대상은 null일 수 없습니다.")
        );
    }
}
