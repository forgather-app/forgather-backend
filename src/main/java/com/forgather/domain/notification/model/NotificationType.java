package com.forgather.domain.notification.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 알림 종류와 템플릿 변수 선언.
 * 문구 템플릿은 notification_template 테이블(V47 시드)에 있고, NotificationRenderer가 생성 시점에 읽어 렌더링한다.
 * 변수 이름은 템플릿의 {변수} 자리표시자와 호출자가 넘기는 변수 Map의 키가 공유하는 계약이다.
 * <p>
 * 새 종류를 추가하려면 상수와 함께 notification_template 시드 마이그레이션을 추가한다.
 * notification.type은 VARCHAR(50)이므로 상수 이름은 50자 이내로 둔다.
 */
public enum NotificationType {

    /**
     * 방문객이 방명록 카드를 남겼을 때 스페이스 호스트에게 보낸다. 대상은 방명록(스페이스 코드)이며 중복 방지 키는 없다.
     * 카드 메시지는 알림에 담지 않는다. 카드가 삭제·숨김 처리돼도 알림은 남으므로 내용을 복사해 두지 않는다.
     */
    GUEST_BOOK_CARD_WRITTEN("nickname"),

    /**
     * 운영자가 고른 공지를 탈퇴하지 않은 호스트 전원에게 알린다. 공지 등록만으로는 보내지 않는다.
     * 대상은 공지(공지 id)이고, 중복 방지 키 NOTICE:{noticeId}:{hostId}로 같은 공지를 두 번 만들지 않는다.
     */
    NOTICE_PUBLISHED("noticeTitle"),
    ;

    private final Set<String> variables;

    NotificationType(String... variables) {
        this.variables = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(variables)));
    }

    /**
     * 템플릿에 쓸 수 있는 변수 이름. 선언 순서를 유지하며 수정할 수 없다.
     */
    public Set<String> variables() {
        return variables;
    }
}
