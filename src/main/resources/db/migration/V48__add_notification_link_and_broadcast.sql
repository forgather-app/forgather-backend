-- 백오피스 알림 생성 (#264)
-- 관리자가 공지와 무관하게 제목·본문·분류·링크를 직접 써서 탈퇴하지 않은 호스트 전원에게 알림을 보낸다.

-- 알림을 눌렀을 때 이동할 주소. https://로 시작하는 URL이며, 이동할 곳이 없으면 NULL이다.
-- target_type은 분류로 쓰고 이동은 link가 맡는다. 시스템이 만드는 알림(방명록 등)은 link가 NULL이다.
ALTER TABLE `notification`
    ADD COLUMN `link` VARCHAR(1000) NULL AFTER `target_key`;

-- 관리자 발송 이력. 발송 1건이 1행이며, id가 중복 방지 키(BROADCAST:{id}:{hostId})의 재료다.
-- created_count는 이 발송으로 만들어진 알림 수다. title·body 길이는 notification과 같은 규칙(표시 글자 수의 10배)이다.
CREATE TABLE `notification_broadcast`
(
    `id`            BIGINT        NOT NULL AUTO_INCREMENT,
    `admin_user_id` BIGINT        NOT NULL,
    `title`         VARCHAR(1000) NOT NULL,
    `body`          VARCHAR(5000) NOT NULL,
    `target_type`   VARCHAR(30)   NULL,
    `link`          VARCHAR(1000) NULL,
    `created_count` INT           NOT NULL DEFAULT 0,
    `created_at`    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updated_at`    TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `deleted_at`    TIMESTAMP     NULL,
    PRIMARY KEY (`id`)
);

ALTER TABLE `notification_broadcast`
    ADD CONSTRAINT `FK_admin_user_TO_notification_broadcast` FOREIGN KEY (`admin_user_id`) REFERENCES `admin_user` (`id`);
