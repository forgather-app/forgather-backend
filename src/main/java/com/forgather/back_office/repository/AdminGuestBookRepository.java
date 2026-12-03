package com.forgather.back_office.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.forgather.back_office.dto.AdminGuestBookSpaceResponse;
import com.forgather.back_office.dto.AdminGuestBookSummaryResponse;
import com.forgather.domain.guestbook.model.GuestBookCard;
import com.forgather.global.exception.NotFoundException;

public interface AdminGuestBookRepository {

    @Query(
        value = """
            SELECT new com.forgather.back_office.dto.AdminGuestBookSummaryResponse(
                g.id, g.createdAt, s.code, s.name, g.nickname,
                CASE WHEN LENGTH(g.message) > 100 THEN CONCAT(SUBSTRING(g.message, 1, 100), '…')
                     ELSE g.message END,
                (SELECT COUNT(p.id) FROM GuestBookCardPhoto p WHERE p.guestBookCard = g AND p.deletedAt IS NULL)
            )
            FROM GuestBookCard g JOIN g.space s
            WHERE g.deletedAt IS NULL AND s.deletedAt IS NULL
                AND (:spaceCode IS NULL OR s.code = :spaceCode)
            ORDER BY g.createdAt DESC, g.id DESC
            """,
        countQuery = """
            SELECT COUNT(g)
            FROM GuestBookCard g JOIN g.space s
            WHERE g.deletedAt IS NULL AND s.deletedAt IS NULL
                AND (:spaceCode IS NULL OR s.code = :spaceCode)
            """
    )
    Page<AdminGuestBookSummaryResponse> findAllActive(@Param("spaceCode") String spaceCode, Pageable pageable);

    @Query("""
        SELECT g
        FROM GuestBookCard g JOIN FETCH g.space s
        WHERE g.id = :guestBookId AND g.deletedAt IS NULL AND s.deletedAt IS NULL
        """)
    Optional<GuestBookCard> findActiveByIdWithSpace(@Param("guestBookId") Long guestBookId);

    default GuestBookCard getActiveByIdWithSpaceOrThrow(Long guestBookId) {
        return findActiveByIdWithSpace(guestBookId)
            .orElseThrow(() -> new NotFoundException("존재하지 않는 방명록입니다. guestBookId: " + guestBookId));
    }

    @Query("""
        SELECT new com.forgather.back_office.dto.AdminGuestBookSpaceResponse(s.code, s.name)
        FROM Space s
        WHERE s.deletedAt IS NULL
        ORDER BY s.name ASC, s.id ASC
        """)
    List<AdminGuestBookSpaceResponse> findAllActiveSpaceOptions();
}
