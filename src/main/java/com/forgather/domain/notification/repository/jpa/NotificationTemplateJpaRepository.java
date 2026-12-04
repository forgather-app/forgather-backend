package com.forgather.domain.notification.repository.jpa;

import org.springframework.data.jpa.repository.JpaRepository;

import com.forgather.domain.notification.model.NotificationTemplate;
import com.forgather.domain.notification.repository.NotificationTemplateRepository;

public interface NotificationTemplateJpaRepository
    extends JpaRepository<NotificationTemplate, Long>, NotificationTemplateRepository {
}
