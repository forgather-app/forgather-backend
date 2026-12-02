package com.forgather.domain.notification.event;

import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import com.forgather.domain.notification.service.NotificationBroadcastCommand;
import com.forgather.domain.notification.service.NotificationService;

import lombok.extern.slf4j.Slf4j;

/**
 * 기능 트랜잭션이 커밋된 뒤 탈퇴하지 않은 호스트 전원에게 알림을 만든다.
 * {@link NotificationRequestedEventListener}와 같은 경계로, 알림 생성 실패가 기능의 실패로 전파되지 않게 한다.
 * 중복은 SQL이 건너뛰므로 충돌 예외를 따로 처리하지 않는다.
 */
@Slf4j
@Component
public class NotificationBroadcastRequestedEventListener {

    private final NotificationService notificationService;
    private final TransactionTemplate transactionTemplate;

    public NotificationBroadcastRequestedEventListener(
        NotificationService notificationService,
        PlatformTransactionManager transactionManager
    ) {
        this.notificationService = notificationService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 요청 스레드에서 커밋 직후 동기로, 반드시 새 트랜잭션(REQUIRES_NEW)에서 실행한다.
     * 커밋 실패까지 잡기 위해 리스너에 {@code @Transactional}을 붙이지 않고 트랜잭션 바깥에서 예외를 처리한다.
     * 실패는 로그만 남기고 삼킨다. 트랜잭션 밖에서 발행하면 즉시 새 트랜잭션에서 만든다(fallbackExecution).
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handle(NotificationBroadcastRequestedEvent event) {
        NotificationBroadcastCommand command = event.command();
        long startedAt = System.nanoTime();
        try {
            Integer created = transactionTemplate.execute(
                status -> notificationService.createForAllActiveHosts(command));
            logCreated(command, created, elapsedMillis(startedAt));
        } catch (RuntimeException e) {
            log.error("호스트 전원 알림 생성에 실패했습니다. 기능 트랜잭션은 커밋된 상태입니다. "
                    + "type: {}, target: {}, dedupeKeyPrefix: {}, elapsedMs: {}",
                command.type(), command.target(), command.dedupeKeyPrefix(), elapsedMillis(startedAt), e);
        }
    }

    /**
     * 한 건도 만들지 못한 실행은 정상 완료와 구분되도록 WARN으로 남긴다.
     * 이미 만든 알림을 다시 요청했거나 활성 호스트가 없을 때만 0건이 된다.
     */
    private void logCreated(NotificationBroadcastCommand command, Integer created, long elapsedMs) {
        if (created == null || created == 0) {
            log.warn("호스트 전원 알림이 한 건도 생성되지 않았습니다. type: {}, target: {}, dedupeKeyPrefix: {}, elapsedMs: {}",
                command.type(), command.target(), command.dedupeKeyPrefix(), elapsedMs);
            return;
        }
        log.info("호스트 전원 알림을 생성했습니다. type: {}, target: {}, dedupeKeyPrefix: {}, created: {}, elapsedMs: {}",
            command.type(), command.target(), command.dedupeKeyPrefix(), created, elapsedMs);
    }

    private long elapsedMillis(long startedAt) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
    }
}
