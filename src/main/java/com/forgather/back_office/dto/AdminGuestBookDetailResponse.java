package com.forgather.back_office.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.forgather.domain.guestbook.model.GuestBookCard;

public record AdminGuestBookDetailResponse(
    LocalDateTime createdAt,
    String spaceCode,
    String spaceName,
    String nickname,
    String message,
    List<PhotoResponse> photos
) {

    public static AdminGuestBookDetailResponse of(GuestBookCard guestBook, List<PhotoResponse> photos) {
        return new AdminGuestBookDetailResponse(
            guestBook.getCreatedAt(),
            guestBook.getSpace().getCode(),
            guestBook.getSpace().getName(),
            guestBook.getNickname(),
            guestBook.getMessage(),
            photos
        );
    }

    public record PhotoResponse(
        String originalName,
        String url
    ) {
    }
}
