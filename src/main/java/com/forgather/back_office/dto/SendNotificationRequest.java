package com.forgather.back_office.dto;

import com.forgather.domain.notification.model.Notification;
import com.forgather.domain.notification.model.NotificationTargetType;
import com.forgather.global.validation.TextSize;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 관리자가 호스트 전원에게 보내는 알림. 제목·본문은 관리자가 쓴 문구를 그대로 저장한다.
 * 길이 제한은 알림 저장 규칙(제목 100자, 본문 500자, 표시 글자 수 기준)과 같다.
 *
 * @param targetType 알림 분류. 고르지 않으면 null
 * @param link       알림을 눌렀을 때 이동할 주소. https://로 시작하는 URL. 없으면 null
 */
public record SendNotificationRequest(
    @NotBlank
    @TextSize(max = 100)
    String title,

    @NotBlank
    @TextSize(max = 500)
    String body,

    NotificationTargetType targetType,

    @Size(max = Notification.MAX_LINK_LENGTH)
    @Pattern(regexp = SendNotificationRequest.LINK_PATTERN, message = "링크는 https://로 시작해야 합니다")
    String link
) {

    /**
     * https://로 시작하는 URL만 허용한다. 공백을 포함할 수 없다.
     * 서비스 안의 화면도 전체 주소로 받는다. 클라이언트가 링크의 도메인을 보고 앱 안에서 이동할지 브라우저로 열지 정한다.
     */
    public static final String LINK_PATTERN = "^https://\\S+$";
}
