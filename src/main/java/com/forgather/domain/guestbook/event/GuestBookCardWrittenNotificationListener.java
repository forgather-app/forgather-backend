package com.forgather.domain.guestbook.event;

import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import com.forgather.domain.guestbook.service.GuestBookCardWrittenNotification;
import com.forgather.domain.notification.event.NotificationRequestedEvent;
import com.forgather.domain.notification.service.NotificationCommand;
import com.forgather.domain.space.repository.SpaceHostRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * 방명록 작성이 커밋된 뒤 스페이스 호스트를 조회해 알림 생성을 요청한다.
 * <p>
 * 작성 트랜잭션에는 알림 관련 조회나 검증을 두지 않으므로, 호스트 조회와 요청 조립의 어떤 실패도 방명록 작성을 실패시키지 않는다.
 * 실패는 로그만 남기고 삼킨다. 호스트가 탈퇴해 없으면 요청하지 않는다. 요청 스레드에서 커밋 직후 동기로 실행한다.
 * <p>
 * 호스트는 읽기 전용 새 트랜잭션(REQUIRES_NEW)에서 조회하고, 그 트랜잭션이 끝난 뒤 {@link NotificationRequestedEvent}를 발행한다.
 * 알림 저장과 그 실패 처리는 다른 단건 알림과 같이 {@code NotificationRequestedEventListener}가 맡는다.
 * 커밋 후 리스너 안에서는 트랜잭션 동기화가 이미 해제돼 있어, 여기서 발행한 이벤트는 트랜잭션 밖 발행으로 취급된다.
 * 그래서 받는 리스너의 {@code fallbackExecution = true}에 의존한다. 그 옵션이 없으면 이벤트는 처리되지 않고 버려진다.
 */
@Slf4j
@Component
public class GuestBookCardWrittenNotificationListener {

    private final SpaceHostRepository spaceHostRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;

    public GuestBookCardWrittenNotificationListener(
        SpaceHostRepository spaceHostRepository,
        ApplicationEventPublisher eventPublisher,
        PlatformTransactionManager transactionManager
    ) {
        this.spaceHostRepository = spaceHostRepository;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.transactionTemplate.setReadOnly(true);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handle(GuestBookCardWrittenEvent event) {
        try {
            Optional<NotificationCommand> command = transactionTemplate.execute(status -> findCommand(event));
            if (command != null) {
                command.ifPresent(found -> eventPublisher.publishEvent(new NotificationRequestedEvent(found)));
            }
        } catch (RuntimeException e) {
            log.error("방명록 작성 알림 요청에 실패했습니다. 방명록 작성은 커밋된 상태입니다. "
                + "spaceId: {}, guestBookCardId: {}", event.spaceId(), event.guestBookCardId(), e);
        }
    }

    private Optional<NotificationCommand> findCommand(GuestBookCardWrittenEvent event) {
        return spaceHostRepository.findBySpaceIdAndDeletedAtIsNullWithHost(event.spaceId())
            .map(spaceHost -> GuestBookCardWrittenNotification.of(
                spaceHost.getHost(), event.spaceCode(), event.nickname()));
    }
}
