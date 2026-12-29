package com.forgather.domain.notification.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.notification.dto.NotificationsResponse;
import com.forgather.domain.notification.dto.UnreadNotificationCountResponse;
import com.forgather.domain.notification.service.NotificationService;
import com.forgather.global.auth.annotation.LoginHost;
import com.forgather.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "Notification: 알림", description = "알림 관련 API")
@RequiredArgsConstructor
@RequestMapping("/notifications")
@RestController
public class NotificationController {

    private final NotificationService notificationService;

    @SecurityRequirement(name = "cookieAuth")
    @Operation(summary = "알림함 목록 조회",
        description = "로그인한 호스트의 알림을 조회합니다. 페이지는 1부터 시작하고 기본 크기는 15입니다. "
            + "정렬은 요청과 관계없이 생성일과 id 내림차순입니다. 삭제된 알림은 포함하지 않습니다.",
        parameters = {
            @Parameter(
                name = "page",
                description = "페이지 번호 (1부터 시작)",
                schema = @Schema(type = "integer", minimum = "1"),
                example = "1"
            ),
            @Parameter(
                name = "size",
                description = "페이지 크기",
                schema = @Schema(type = "integer", minimum = "1"),
                example = "15"
            )
        }
    )
    @GetMapping
    public ResponseEntity<ApiResponse<NotificationsResponse>> getNotifications(
        @LoginHost Host host,
        @Parameter(hidden = true)
        @PageableDefault(size = 15) Pageable pageable
    ) {
        var response = notificationService.getNotifications(host, pageable);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @SecurityRequirement(name = "cookieAuth")
    @Operation(summary = "읽지 않은 알림 개수 조회",
        description = "로그인한 호스트의 읽지 않은 알림 개수를 조회합니다. 99+ 같은 표시 상한은 클라이언트가 처리합니다.")
    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<UnreadNotificationCountResponse>> countUnread(@LoginHost Host host) {
        var response = notificationService.countUnread(host);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @SecurityRequirement(name = "cookieAuth")
    @Operation(summary = "알림 개별 읽음 처리",
        description = "로그인한 호스트의 알림 한 건을 읽음 처리합니다. 사용자가 알림을 눌렀을 때 호출합니다. "
            + "멱등이며, 이미 읽은 알림에 다시 호출해도 200을 응답하고 처음 읽은 시각을 유지합니다. "
            + "존재하지 않는 알림, 삭제된 알림, 다른 호스트의 알림은 404로 응답합니다. "
            + "알림함 목록을 조회하는 것만으로는 읽음 처리되지 않습니다.")
    @PatchMapping("/{notificationId}/read")
    public ResponseEntity<ApiResponse<Void>> read(
        @LoginHost Host host,
        @Parameter(description = "알림 ID", example = "1")
        @PathVariable Long notificationId
    ) {
        notificationService.read(host, notificationId);
        return ResponseEntity.ok(ApiResponse.success());
    }
}
