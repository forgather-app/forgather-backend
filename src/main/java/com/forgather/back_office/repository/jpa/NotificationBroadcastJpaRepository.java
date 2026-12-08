package com.forgather.back_office.repository.jpa;

import org.springframework.data.jpa.repository.JpaRepository;

import com.forgather.back_office.model.NotificationBroadcast;
import com.forgather.back_office.repository.NotificationBroadcastRepository;

public interface NotificationBroadcastJpaRepository
    extends JpaRepository<NotificationBroadcast, Long>, NotificationBroadcastRepository {
}
