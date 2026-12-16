package com.forgather.back_office.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.forgather.back_office.annotation.Admin;
import com.forgather.back_office.dto.AdminNotificationBroadcastResponse;
import com.forgather.back_office.dto.AdminNotificationBroadcastsResponse;
import com.forgather.back_office.dto.SendNotificationRequest;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.service.AdminNotificationService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/admin/notifications")
@RequiredArgsConstructor
public class AdminNotificationController {

    private final AdminNotificationService adminNotificationService;

    @PostMapping
    public ResponseEntity<AdminNotificationBroadcastResponse> send(
        @Valid @RequestBody SendNotificationRequest request,
        @Admin AdminUser adminUser
    ) {
        var response = adminNotificationService.send(request, adminUser);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<AdminNotificationBroadcastsResponse> getBroadcasts(
        @PageableDefault(size = 15, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable pageable,
        @Admin AdminUser adminUser
    ) {
        var response = adminNotificationService.getBroadcasts(pageable);
        return ResponseEntity.ok(response);
    }
}
