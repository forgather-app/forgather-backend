package com.forgather.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.forgather.container.TestOnContainer;
import com.forgather.domain.notification.model.NotificationContent;
import com.forgather.domain.notification.model.NotificationTemplate;
import com.forgather.domain.notification.model.NotificationType;
import com.forgather.domain.notification.repository.NotificationTemplateRepository;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

/**
 * Flyway V47이 넣은 템플릿 시드로 렌더링한다. 시드를 지우는 테스트는 테스트 트랜잭션 롤백으로 복구된다.
 */
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Transactional
class NotificationRendererTest extends TestOnContainer {

    private final NotificationRenderer notificationRenderer;
    private final NotificationTemplateRepository notificationTemplateRepository;
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public NotificationRendererTest(
        NotificationRenderer notificationRenderer,
        NotificationTemplateRepository notificationTemplateRepository,
        JdbcTemplate jdbcTemplate
    ) {
        this.notificationRenderer = notificationRenderer;
        this.notificationTemplateRepository = notificationTemplateRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 새 종류를 추가하면서 시드 마이그레이션을 빠뜨리면 그 종류의 알림 생성이 모두 실패한다. 이를 PR 단계에서 잡는다.
     */
    @DisplayName("템플릿을 쓰는 모든 알림 종류에 템플릿 시드 행이 있다")
    @Test
    void everyTypeHasTemplate() {
        // when & then
        assertThat(Arrays.stream(NotificationType.values()).filter(NotificationType::usesTemplate))
            .allSatisfy(type -> assertThat(notificationTemplateRepository.findByTypeAndDeletedAtIsNull(type))
                .as("notification_template 시드가 없는 종류: %s", type)
                .isPresent());
    }

    @DisplayName("방명록 작성 알림의 시드 템플릿에는 언제 누구에게 보내는지 설명이 들어 있다")
    @Test
    void seedHasDescription() {
        // when
        NotificationTemplate template =
            notificationTemplateRepository.getByTypeOrThrow(NotificationType.GUEST_BOOK_CARD_WRITTEN);

        // then
        assertThat(template.getDescription()).isEqualTo("방문객이 방명록 카드를 남겼을 때 그 스페이스의 호스트에게 보내는 알림");
    }

    @DisplayName("방명록 작성 알림은 시드 템플릿으로 닉네임 제목과 고정 문구 본문을 만든다")
    @Test
    void renderGuestBookCardWritten() {
        // when
        NotificationContent content = notificationRenderer.render(
            NotificationType.GUEST_BOOK_CARD_WRITTEN, Map.of("nickname", "레오"));

        // then
        assertAll(
            () -> assertThat(content.title()).isEqualTo("레오님이 방명록을 남겼어요"),
            () -> assertThat(content.body()).isEqualTo("방명록에서 확인해 보세요")
        );
    }

    @DisplayName("공지 등록 알림은 시드 템플릿으로 고정 제목과 공지 제목 본문을 만든다")
    @Test
    void renderNoticePublished() {
        // when
        NotificationContent content = notificationRenderer.render(
            NotificationType.NOTICE_PUBLISHED, Map.of("noticeTitle", "11월 정기 점검 안내"));

        // then
        assertAll(
            () -> assertThat(content.title()).isEqualTo("공지가 도착했어요."),
            () -> assertThat(content.body()).isEqualTo("11월 정기 점검 안내")
        );
    }

    @DisplayName("DB에서 바꾼 템플릿이 다음 렌더링에 바로 반영된다")
    @Test
    void renderUpdatedTemplate() {
        // given
        jdbcTemplate.update("UPDATE notification_template SET title_template = ? WHERE type = ?",
            "새 방명록: {nickname}", NotificationType.GUEST_BOOK_CARD_WRITTEN.name());

        // when
        NotificationContent content = notificationRenderer.render(
            NotificationType.GUEST_BOOK_CARD_WRITTEN, Map.of("nickname", "레오"));

        // then
        assertThat(content.title()).isEqualTo("새 방명록: 레오");
    }

    @DisplayName("종류의 템플릿이 soft delete되어 있으면 서버 오류로 분류한 예외를 던진다")
    @Test
    void throwExceptionWhenTemplateIsSoftDeleted() {
        // given
        jdbcTemplate.update("UPDATE notification_template SET deleted_at = NOW() WHERE type = ?",
            NotificationType.NOTICE_PUBLISHED.name());

        // when & then
        assertThatThrownBy(() -> notificationRenderer.render(
            NotificationType.NOTICE_PUBLISHED, Map.of("noticeTitle", "공지")))
            .isInstanceOfSatisfying(BaseException.class, exception ->
                assertThat(exception.getStatusCode()).isEqualTo(500))
            .hasMessageContaining("알림 템플릿이 없습니다.");
    }

    @DisplayName("종류의 템플릿 행이 없으면 서버 오류로 분류한 예외를 던진다")
    @Test
    void throwExceptionWhenTemplateIsMissing() {
        // given
        jdbcTemplate.update("DELETE FROM notification_template WHERE type = ?",
            NotificationType.NOTICE_PUBLISHED.name());

        // when & then
        assertThatThrownBy(() -> notificationRenderer.render(
            NotificationType.NOTICE_PUBLISHED, Map.of("noticeTitle", "공지")))
            .isInstanceOfSatisfying(BaseException.class, exception ->
                assertThat(exception.getStatusCode()).isEqualTo(500))
            .hasMessageContaining("알림 템플릿이 없습니다. type: NOTICE_PUBLISHED");
    }

    @DisplayName("알림 종류가 null이면 예외를 던진다")
    @Test
    void throwExceptionWhenTypeIsNull() {
        // when & then
        assertThatThrownBy(() -> notificationRenderer.render(null, Map.of()))
            .isInstanceOf(BaseNullPointerException.class)
            .hasMessageContaining("알림 종류는 null일 수 없습니다.");
    }
}
