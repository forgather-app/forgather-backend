package com.forgather.back_office.dto;

import java.util.List;

import org.springframework.data.domain.Page;

public record AdminGuestBookResponse(
    List<AdminGuestBookSummaryResponse> guestBooks,
    int currentPage,
    long totalCount,
    int totalPages
) {

    public static AdminGuestBookResponse from(Page<AdminGuestBookSummaryResponse> guestBooks) {
        return new AdminGuestBookResponse(
            guestBooks.getContent(),
            guestBooks.getNumber() + 1,
            guestBooks.getTotalElements(),
            guestBooks.getTotalPages()
        );
    }
}
