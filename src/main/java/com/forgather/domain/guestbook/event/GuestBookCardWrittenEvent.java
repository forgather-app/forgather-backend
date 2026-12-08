package com.forgather.domain.guestbook.event;

/**
 * 방명록 카드가 작성됐다는 사실.
 * <p>
 * 방명록 알림 정책이 정해지지 않아 지금은 이 이벤트를 발행하는 곳이 없다. 방명록을 작성해도 알림이 만들어지지 않는다.
 * <p>
 * 다시 발행한다면 작성 트랜잭션에서는 이미 가진 값을 담아 발행만 하고, 조회나 검증을 하지 않는다.
 * 알림에 필요한 호스트 조회와 요청 조립은 커밋 뒤 {@link GuestBookCardWrittenNotificationListener}가 별도 트랜잭션에서 한다.
 * 그래야 알림 준비 과정의 실패가 방명록 작성을 롤백시키지 않는다. 같은 이유로 이 레코드는 값을 검증하지 않는다.
 *
 * @param spaceId 카드가 작성된 스페이스의 id
 * @param spaceCode 카드가 작성된 스페이스의 코드
 * @param guestBookCardId 작성된 카드의 id. 알림 요청이 실패했을 때 어떤 카드인지 로그로 추적하는 데 쓴다
 * @param nickname 카드 작성자 닉네임
 */
public record GuestBookCardWrittenEvent(
    Long spaceId,
    String spaceCode,
    Long guestBookCardId,
    String nickname
) {
}
