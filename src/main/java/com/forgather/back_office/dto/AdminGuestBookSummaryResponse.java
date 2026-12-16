package com.forgather.back_office.dto;

import java.time.LocalDateTime;

public record AdminGuestBookSummaryResponse(
    Long id,
    LocalDateTime createdAt,
    String spaceCode,
    String spaceName,
    String nickname,
    String messagePreview,
    long photoCount
) {
}
