package com.forgather.domain.notification.model;

/**
 * 알림이 무엇에 관한 것인지 나타내는 분류. 알림함에서 아이콘이나 묶음을 정하는 데 쓴다.
 * 시스템이 만드는 알림은 대상 키(target_key)와 함께 저장해 이동 대상으로도 쓰고,
 * 관리자가 보내는 알림은 분류로만 쓰며 이동할 곳은 링크(link)에 따로 저장한다.
 * 새 종류 추가 시 DDL 변경은 필요 없다 (notification.target_type은 VARCHAR(30)이므로 상수 이름은 30자 이내).
 */
public enum NotificationTargetType {
    GUEST_BOOK,
    NOTICE,
    SPACE,
    /**
     * 서비스 밖의 페이지에 관한 알림.
     */
    EXTERNAL,
    ;
}
