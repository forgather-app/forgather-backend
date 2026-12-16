package com.forgather.domain.notification.model;

/**
 * 템플릿을 렌더링한 알림 제목과 본문. 길이·공백 검증은 {@link Notification#validateContent(String, String)}가 맡는다.
 *
 * @param title 렌더링한 제목
 * @param body  렌더링한 본문
 */
public record NotificationContent(
    String title,
    String body
) {
}
