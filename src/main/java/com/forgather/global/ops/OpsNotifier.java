package com.forgather.global.ops;

/**
 * 운영 채널로 알림을 보낸다.
 */
public interface OpsNotifier {

    /**
     * 트랜잭션과 무관하게 바로 비동기 전송을 요청하고 반환한다. 트랜잭션 안에서 호출하면 이후 롤백되어도 전송된다.
     * 전송 실패는 호출자에게 전파하지 않으며, 재시도하지 않으므로 유실될 수 있다.
     */
    void sendAsync(OpsMessage message);
}
