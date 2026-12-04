-- 공지 알림 수동 발송 시각 (#264). 관리자가 백오피스에서 공지 알림을 보내 알림이 1건 이상 만들어졌을 때만 기록한다.
-- 재발송으로 새로 가입한 호스트에게 알림이 만들어지면 그 시각으로 갱신하고, 0건이면 바꾸지 않는다.
-- 발송 여부를 notification 테이블에서 집계하지 않고 공지에 두는 이유: 목록 조회가 단순하고, 알림 행을 정리해도 이력이 남는다.
-- NULL이면 아직 발송하지 않은 공지다.
ALTER TABLE `notice`
    ADD COLUMN `notification_sent_at` TIMESTAMP NULL AFTER `body`;
