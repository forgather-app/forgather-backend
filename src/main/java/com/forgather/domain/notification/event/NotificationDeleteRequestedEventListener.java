package com.forgather.domain.notification.event;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import com.forgather.domain.notification.service.NotificationService;

import lombok.extern.slf4j.Slf4j;

/**
 * 기능 트랜잭션이 커밋된 뒤 삭제된 대상을 가리키는 알림을 soft delete한다.
 * 생성 리스너와 같은 경계로, 알림 쪽 실패가 대상 삭제를 되돌리지 않게 한다.
 * 실패하면 대상은 지워졌는데 알림이 남는다. 인앱 알림에서는 허용하고 error 로그로 드러낸다.
 */
@Slf4j
@Component
public class NotificationDeleteRequestedEventListener {

    private final NotificationService notificationService;
    private final TransactionTemplate transactionTemplate;

    public NotificationDeleteRequestedEventListener(
        NotificationService notificationService,
        PlatformTransactionManager transactionManager
    ) {
        this.notificationService = notificationService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 요청 스레드에서 커밋 직후 동기로, 반드시 새 트랜잭션(REQUIRES_NEW)에서 실행한다.
     * 실패는 로그만 남기고 삼킨다. 트랜잭션 밖에서 발행하면 즉시 새 트랜잭션에서 처리한다(fallbackExecution).
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handle(NotificationDeleteRequestedEvent event) {
        try {
            Integer deleted = transactionTemplate.execute(
                status -> notificationService.deleteAllByTarget(event.type(), event.target()));
            log.info("대상 알림을 삭제했습니다. type: {}, target: {}, deleted: {}", event.type(), event.target(), deleted);
        } catch (RuntimeException e) {
            log.error("대상 알림 삭제에 실패했습니다. 기능 트랜잭션은 커밋된 상태입니다. type: {}, target: {}",
                event.type(), event.target(), e);
        }
    }
}
