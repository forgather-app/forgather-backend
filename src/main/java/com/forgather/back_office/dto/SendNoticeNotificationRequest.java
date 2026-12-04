package com.forgather.back_office.dto;

import com.forgather.global.validation.TextSize;

import jakarta.validation.constraints.NotBlank;

/**
 * 관리자가 공지 알림을 보낼 때 직접 쓰는 제목·본문. 길이 상한은 알림 저장 규칙(제목 100자, 본문 500자)과 같다.
 */
public record SendNoticeNotificationRequest(
    @NotBlank
    @TextSize(max = 100)
    String title,

    @NotBlank
    @TextSize(max = 500)
    String body
) {
}
