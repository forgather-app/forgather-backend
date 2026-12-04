package com.forgather.domain.notice.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;

import com.forgather.domain.notice.model.Notice;
import com.forgather.global.exception.BaseNullPointerException;
import com.forgather.global.exception.NotFoundException;

public interface NoticeRepository {

    Notice save(Notice notice);

    Optional<Notice> findByIdAndDeletedAtIsNull(Long id);

    /**
     * 공지 행에 배타 락(SELECT ... FOR UPDATE)을 걸어 조회한다.
     * 같은 공지의 알림 발송을 직렬화해, 동시 요청의 INSERT … SELECT가 서로의 공유 락을 기다리다 데드락으로 끝나는 것을 막는다.
     * 공지 수정도 이 잠금으로 시작해, 발송 중에 읽은 빈 발송 시각으로 발송 결과를 덮어쓰지 않게 한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Notice> findWithLockByIdAndDeletedAtIsNull(Long id);

    Page<Notice> findAllByDeletedAtIsNull(Pageable pageable);

    default Notice getByIdAndDeletedAtIsNullOrThrow(Long id) {
        if (id == null) {
            throw new BaseNullPointerException("공지의 id는 null일 수 없습니다. id: " + id);
        }
        return findByIdAndDeletedAtIsNull(id)
            .orElseThrow(() -> new NotFoundException("존재하지 않는 공지입니다. id: " + id));
    }

    default Notice getByIdAndDeletedAtIsNullWithLockOrThrow(Long id) {
        if (id == null) {
            throw new BaseNullPointerException("공지의 id는 null일 수 없습니다. id: " + id);
        }
        return findWithLockByIdAndDeletedAtIsNull(id)
            .orElseThrow(() -> new NotFoundException("존재하지 않는 공지입니다. id: " + id));
    }
}
