-- 알림 문구 템플릿 (#263). 종류(NotificationType 상수 이름)당 1행.
-- 제목·본문은 {변수} 자리표시자를 쓰며, 변수 이름은 NotificationType 상수가 선언한 것만 허용한다.
-- description은 이 템플릿이 언제 누구에게 보내는 알림에 쓰이는지 운영자가 알아보기 위한 설명이다. 렌더링에는 쓰지 않는다.
-- 알림 행(notification.title·body)은 생성 시점에 렌더링한 문자열을 저장하므로 템플릿을 바꿔도 과거 알림은 변하지 않는다.
-- 어드민 생성·수정·삭제 화면과 로컬 캐시는 후속 이슈다. 그때까지 이 테이블은 시드로만 채우고, 고쳐야 하면 마이그레이션으로 한다.
-- 삭제는 soft delete(deleted_at)이며 조회는 삭제되지 않은 행만 본다. 삭제된 행도 type UNIQUE를 차지한다.
-- 컬럼 길이는 notification.title·body와 같다(표시 글자 수 100자·500자의 10배, V34 규칙).
-- 테스트의 cleanup.sql은 이 테이블을 비우지 않는다. 비우면 시드가 사라져 알림 생성이 모두 실패한다.
CREATE TABLE `notification_template`
(
    `id`             BIGINT        NOT NULL AUTO_INCREMENT,
    `type`           VARCHAR(50)   NOT NULL,
    `description`    VARCHAR(255)  NOT NULL,
    `title_template` VARCHAR(1000) NOT NULL,
    `body_template`  VARCHAR(5000) NOT NULL,
    `created_at`     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`     TIMESTAMP     NULL,
    PRIMARY KEY (`id`),
    CONSTRAINT `UK_notification_template_type` UNIQUE (`type`)
);

INSERT INTO `notification_template` (`type`, `description`, `title_template`, `body_template`)
VALUES ('GUEST_BOOK_CARD_WRITTEN', '방문객이 방명록 카드를 남겼을 때 그 스페이스의 호스트에게 보내는 알림',
        '{nickname}님이 방명록을 남겼어요', '방명록에서 확인해 보세요'),
       ('NOTICE_PUBLISHED', '운영자가 선택한 공지를 탈퇴하지 않은 호스트 전원에게 알릴 때 보내는 알림',
        '공지가 도착했어요.', '{noticeTitle}');
