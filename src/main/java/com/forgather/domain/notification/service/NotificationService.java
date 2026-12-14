package com.forgather.domain.notification.service;

import java.time.LocalDateTime;
import java.time.ZoneId;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.dto.NotificationsResponse;
import com.forgather.domain.notification.dto.UnreadNotificationCountResponse;
import com.forgather.domain.notification.model.Notification;
import com.forgather.domain.notification.model.NotificationContent;
import com.forgather.domain.notification.model.NotificationTarget;
import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.repository.NotificationRepository;
import com.forgather.global.exception.BaseNullPointerException;
import com.forgather.global.exception.ConflictException;
import com.forgather.global.exception.ConstraintViolations;

import lombok.RequiredArgsConstructor;

/**
 * 알림 생성과 알림함 조회·읽음 처리. 전송(outbox·폴러·FCM)은 후속 이슈에서 다룬다.
 * 제목·본문은 notification_template의 템플릿을 {@link NotificationRenderer}로 렌더링해 저장한다.
 * <p>
 * 기능 도메인은 단건 알림 생성({@link #create(NotificationCommand)})을 자기 트랜잭션 안에서 직접 호출하지 않는다. 알림 생성·발송은 기능의 성공과 분리해야 하므로,
 * 기능 트랜잭션 안에서 {@link com.forgather.domain.notification.event.NotificationRequestedEvent}를 발행하면 커밋 뒤
 * {@link com.forgather.domain.notification.event.NotificationRequestedEventListener}가 별도 트랜잭션에서 {@link #create(NotificationCommand)}를 호출한다.
 * 알림 생성이 실패해도 기능은 롤백되지 않고, 기능이 롤백되면 알림을 만들지 않는다.
 * <p>
 * 단건 알림 생성은 모두 {@link com.forgather.domain.notification.event.NotificationRequestedEvent}를 발행해 리스너를 거친다.
 * 스케줄러도 같다. 트랜잭션 밖에서 발행하면 fallbackExecution으로 즉시 처리되고, 이벤트마다 새 트랜잭션이 열리며
 * 중복 키 충돌은 건너뛴다. 직접 호출은 리스너와 테스트만 한다.
 * 수신자를 조회해야 알 수 있으면(방명록 작성) 기능 트랜잭션 안에서 조회하지 않는다. 그 조회의 실패가 기능을 롤백시키기 때문이다.
 * 기능 도메인이 자기 이벤트를 발행하고, 기능 도메인의 커밋 후 리스너가 수신자를 조회한 뒤 같은 이벤트를 발행한다.
 * 호스트의 알림 설정은 푸시 수신 여부만 뜻하므로 알림 생성 단계에서는 확인하지 않는다. 알림함 알림은 항상 만든다.
 * 호스트 전원 대상의 대량 생성(관리자 발송 알림)은 이벤트를 거치지 않고 {@link #createForAllActiveHosts(NotificationBroadcastCommand)}를
 * 직접 호출한다. 관리자가 수동으로 보내는 알림은 알림 생성 자체가 요청의 목적이라 분리해서 지킬 기능 트랜잭션이 없고,
 * 실패와 생성 건수를 관리자에게 그대로 돌려줘야 하기 때문이다. 이 경로는 템플릿을 쓰지 않고 관리자가 쓴 제목·본문·링크를 그대로 저장한다.
 * 대상이 삭제돼 알림을 숨길 때는 {@link com.forgather.domain.notification.event.NotificationDeleteRequestedEvent}를 발행한다.
 * <p>
 * 의존 방향은 기능 도메인 → notification → host이며, 이 서비스는 호출자를 모른다.
 */
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationRenderer notificationRenderer;

    /**
     * 종류의 템플릿으로 제목·본문을 렌더링해 알림 한 건을 저장한다. 호출자가 연 트랜잭션에 참여한다.
     * 템플릿이 없거나 변수가 선언과 다르면 서버 오류를 던진다.
     * dedupeKey가 있으면 같은 키의 알림이 이미 있을 때 {@link ConflictException}을 던진다.
     * <p>
     * 한 트랜잭션에서 여러 알림을 만드는 호출자를 위한 규칙:
     * 선조회로 걸러진 중복은 {@code noRollbackFor} 덕분에 트랜잭션을 rollback-only로 만들지 않으므로,
     * 예외를 잡고 다음 대상으로 넘어갈 수 있다. 선조회를 통과한 뒤 동시 저장으로 UNIQUE 위반이 나면
     * 리포지토리 프록시가 이미 rollback-only로 표시한 뒤라, 잡고 계속 진행하면 커밋 시
     * {@code UnexpectedRollbackException}이 난다. 그래서 알림마다 트랜잭션을 나누는 것이 안전하며,
     * 리스너가 이벤트마다 새 트랜잭션을 여는 이유이기도 하다.
     * <p>
     * UNIQUE 위반은 {@code UK_notification_dedupe_key} 위반일 때만 {@link ConflictException}으로 바꾼다.
     * {@code saveAndFlush}는 호출자 트랜잭션에 쌓인 다른 테이블의 변경도 함께 flush하므로,
     * 그 밖의 제약 위반은 원인이 가려지지 않도록 원본 예외를 그대로 전파한다.
     */
    @Transactional(noRollbackFor = ConflictException.class)
    public Notification create(NotificationCommand command) {
        if (command == null) {
            throw new BaseNullPointerException("알림 생성 요청은 null일 수 없습니다.");
        }
        NotificationContent content = notificationRenderer.render(command.type(), command.variables());
        Notification notification = new Notification(
            command.recipient(),
            command.type(),
            content.title(),
            content.body(),
            command.target(),
            command.dedupeKey()
        );
        if (notification.getDedupeKey() == null) {
            return notificationRepository.save(notification);
        }
        return saveWithDedupeKey(notification);
    }

    /**
     * 호스트의 알림함 목록. 삭제된 알림은 제외한다.
     * 요청 정렬은 무시하고 createdAt·id 내림차순으로 고정하며, 페이지 크기는 요청값을 쓴다.
     */
    public NotificationsResponse getNotifications(Host host, Pageable pageable) {
        PageRequest fixedSort = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
            Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return NotificationsResponse.from(notificationRepository.findAllByHostAndDeletedAtIsNull(host, fixedSort));
    }

    /**
     * 호스트의 읽지 않은 알림 개수. 삭제된 알림은 제외한다.
     */
    public UnreadNotificationCountResponse countUnread(Host host) {
        return new UnreadNotificationCountResponse(
            notificationRepository.countByHostAndReadAtIsNullAndDeletedAtIsNull(host));
    }

    @Transactional
    public void read(Host host, Long notificationId) {
        Notification notification = notificationRepository.getByIdAndHostAndDeletedAtIsNullOrThrow(
            notificationId, host
        );
        notification.read(LocalDateTime.now(ZoneId.of("Asia/Seoul")));
    }

    /**
     * 탈퇴하지 않은 호스트 전원에게 같은 내용의 알림을 {@code INSERT … SELECT} 한 문장으로 만든다.
     * 제목·본문은 템플릿을 거치지 않고 요청에 담긴 문구를 그대로 쓴다. 대상 키는 비우고, 이동할 곳은 링크에 저장한다.
     * 중복 방지 키(prefix + hostId)가 이미 있는 호스트는 건너뛰므로 재실행해도 중복이 생기지 않는다.
     * 단건 생성 규칙(이벤트 경유)의 예외 경로이며, 관리자의 수동 발송이 호출자 트랜잭션 안에서 직접 호출한다.
     * 실패는 호출자에게 그대로 전파되어 호출자 트랜잭션을 롤백시킨다.
     * <p>
     * 같은 요청이 동시에 실행돼 {@code UK_notification_dedupe_key} 위반이 나거나, 서로의 공유 락을 기다리다 데드락·락 대기 초과로
     * 끝나면 {@link ConflictException}으로 바꾼다. 한 문장 전체가 실패하므로 이 실행에서 만든 알림은 없다.
     * 그 밖의 제약 위반은 원본 예외를 그대로 전파한다.
     * {@code noRollbackFor}가 없으므로 호출자가 이 예외를 잡고 계속 진행하면 커밋 시 {@code UnexpectedRollbackException}이 난다.
     *
     * @return 생성한 행 수
     */
    @Transactional
    public int createForAllActiveHosts(NotificationBroadcastCommand command) {
        if (command == null) {
            throw new BaseNullPointerException("호스트 전원 알림 생성 요청은 null일 수 없습니다.");
        }
        Notification.validateContent(command.title(), command.body());
        Notification.validateLink(command.link());
        NotificationTargetType targetType = command.targetType();
        try {
            return notificationRepository.insertForAllActiveHosts(
                command.type().name(),
                command.title(),
                command.body(),
                targetType == null ? null : targetType.name(),
                command.link(),
                command.dedupeKeyPrefix(),
                LocalDateTime.now()
            );
        } catch (DataIntegrityViolationException e) {
            if (ConstraintViolations.isViolationOf(e, Notification.UK_DEDUPE_KEY)) {
                throw concurrentBroadcast(command, e);
            }
            throw e;
        } catch (PessimisticLockingFailureException e) {
            // REPEATABLE READ의 INSERT … SELECT는 읽은 행에 공유 next-key 락을 걸어, 동시 실행이 데드락으로 끝날 수 있다
            throw concurrentBroadcast(command, e);
        }
    }

    private ConflictException concurrentBroadcast(NotificationBroadcastCommand command, Throwable cause) {
        return new ConflictException("다른 알림 발송과 충돌했습니다. 잠시 후 다시 시도해 주세요. dedupeKeyPrefix: "
            + command.dedupeKeyPrefix(), cause);
    }

    /**
     * 같은 종류·대상을 가리키는 알림을 모두 soft delete해 알림함에서 제외한다. 멱등이다.
     * {@link com.forgather.domain.notification.event.NotificationDeleteRequestedEventListener}만 호출한다.
     * 벌크 UPDATE 한 문장만 실행하고 같은 트랜잭션에서 알림을 다시 읽지 않는다.
     *
     * @return 삭제한 행 수
     */
    @Transactional
    public int deleteAllByTarget(NotificationType type, NotificationTarget target) {
        if (type == null) {
            throw new BaseNullPointerException("알림 종류는 null일 수 없습니다.");
        }
        if (target == null) {
            throw new BaseNullPointerException("알림 대상은 null일 수 없습니다.");
        }
        return notificationRepository.softDeleteAllByTypeAndTarget(type, target.type(), target.key(),
            LocalDateTime.now());
    }

    private Notification saveWithDedupeKey(Notification notification) {
        String dedupeKey = notification.getDedupeKey();
        // 예상된 중복(스케줄 재실행)은 INSERT를 시도하지 않고 선조회로 거른다. 경합은 아래 UNIQUE 위반으로 잡는다.
        if (notificationRepository.existsByDedupeKey(dedupeKey)) {
            throw alreadyCreated(dedupeKey);
        }
        try {
            return notificationRepository.saveAndFlush(notification);
        } catch (DataIntegrityViolationException e) {
            if (ConstraintViolations.isViolationOf(e, Notification.UK_DEDUPE_KEY)) {
                throw alreadyCreated(dedupeKey, e);
            }
            throw e;
        }
    }

    private ConflictException alreadyCreated(String dedupeKey) {
        return new ConflictException(alreadyCreatedMessage(dedupeKey));
    }

    private ConflictException alreadyCreated(String dedupeKey, Throwable cause) {
        return new ConflictException(alreadyCreatedMessage(dedupeKey), cause);
    }

    private String alreadyCreatedMessage(String dedupeKey) {
        return "이미 생성된 알림입니다. dedupeKey: " + dedupeKey;
    }
}
