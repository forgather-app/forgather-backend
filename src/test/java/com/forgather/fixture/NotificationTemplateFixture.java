package com.forgather.fixture;

import com.forgather.domain.notification.model.NotificationTemplate;
import com.forgather.domain.notification.model.NotificationType;

/**
 * V47 시드와 같은 문자열의 템플릿. 단위 테스트에서 DB 없이 렌더링 규칙을 확인할 때 쓴다.
 */
public class NotificationTemplateFixture {

    public static final String DESCRIPTION = "테스트용 알림 템플릿";
    public static final String GUEST_BOOK_TITLE_TEMPLATE = "{nickname}님이 방명록을 남겼어요";
    public static final String GUEST_BOOK_BODY_TEMPLATE = "방명록에서 확인해 보세요";
    public static final String NOTICE_TITLE_TEMPLATE = "공지가 도착했어요.";
    public static final String NOTICE_BODY_TEMPLATE = "{noticeTitle}";

    public static NotificationTemplate createGuestBookCardWritten() {
        return create(NotificationType.GUEST_BOOK_CARD_WRITTEN, GUEST_BOOK_TITLE_TEMPLATE, GUEST_BOOK_BODY_TEMPLATE);
    }

    public static NotificationTemplate createNoticePublished() {
        return create(NotificationType.NOTICE_PUBLISHED, NOTICE_TITLE_TEMPLATE, NOTICE_BODY_TEMPLATE);
    }

    public static NotificationTemplate create(NotificationType type, String titleTemplate, String bodyTemplate) {
        return new NotificationTemplate(type, DESCRIPTION, titleTemplate, bodyTemplate);
    }

    public static NotificationTemplate createWithDescription(String description) {
        return new NotificationTemplate(
            NotificationType.NOTICE_PUBLISHED, description, NOTICE_TITLE_TEMPLATE, NOTICE_BODY_TEMPLATE);
    }
}
