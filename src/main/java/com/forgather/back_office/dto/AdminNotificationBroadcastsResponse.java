package com.forgather.back_office.dto;

import java.util.List;

import org.springframework.data.domain.Page;

import com.forgather.back_office.model.NotificationBroadcast;

public record AdminNotificationBroadcastsResponse(
    List<AdminNotificationBroadcastResponse> broadcasts,
    int currentPage,
    int pageSize,
    long totalCount,
    int totalPages
) {

    public static AdminNotificationBroadcastsResponse from(Page<NotificationBroadcast> broadcasts) {
        return new AdminNotificationBroadcastsResponse(
            broadcasts.map(AdminNotificationBroadcastResponse::from).toList(),
            broadcasts.getNumber() + 1, broadcasts.getSize(), broadcasts.getTotalElements(),
            broadcasts.getTotalPages());
    }
}
