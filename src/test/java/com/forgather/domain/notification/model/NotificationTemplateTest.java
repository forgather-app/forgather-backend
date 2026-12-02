package com.forgather.domain.notification.model;

import static com.forgather.fixture.NotificationTemplateFixture.create;
import static com.forgather.fixture.NotificationTemplateFixture.createGuestBookCardWritten;
import static com.forgather.fixture.NotificationTemplateFixture.createNoticePublished;
import static com.forgather.fixture.NotificationTemplateFixture.createWithDescription;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

class NotificationTemplateTest {

    @Nested
    @DisplayName("생성 검증")
    class Creation {

        @DisplayName("종류가 null이면 템플릿을 만들 수 없다")
        @Test
        void rejectNullType() {
            // when & then
            assertThatThrownBy(() -> create(null, "제목", "본문"))
                .isInstanceOf(BaseNullPointerException.class)
                .hasMessageContaining("알림 템플릿의 종류는 null일 수 없습니다.");
        }

        @DisplayName("설명을 주면 템플릿이 그 설명을 보관한다")
        @Test
        void keepDescription() {
            // when
            NotificationTemplate template = createWithDescription("운영자가 공지를 등록했을 때 보내는 알림");

            // then
            assertThat(template.getDescription()).isEqualTo("운영자가 공지를 등록했을 때 보내는 알림");
        }

        @DisplayName("템플릿을 삭제하면 삭제 시각이 기록된다")
        @Test
        void deleteTemplate() {
            // given
            NotificationTemplate template = createNoticePublished();

            // when
            template.delete();

            // then
            assertThat(template.getDeletedAt()).isNotNull();
        }

        @DisplayName("설명이 null이면 템플릿을 만들 수 없다")
        @Test
        void rejectNullDescription() {
            // when & then
            assertThatThrownBy(() -> createWithDescription(null))
                .isInstanceOf(BaseNullPointerException.class)
                .hasMessageContaining("알림 템플릿 설명은 null일 수 없습니다.");
        }

        @DisplayName("설명이 공백만이면 서버 오류로 분류한 예외를 던진다")
        @Test
        void rejectBlankDescription() {
            // when & then
            assertThatThrownBy(() -> createWithDescription("   "))
                .isInstanceOfSatisfying(BaseException.class, exception ->
                    assertThat(exception.getStatusCode()).isEqualTo(500))
                .hasMessageContaining("알림 템플릿 설명은 공백만 입력할 수 없습니다.");
        }

        @DisplayName("설명은 255자까지 허용하고 256자부터 예외를 던진다")
        @Test
        void rejectTooLongDescription() {
            // when & then
            assertAll(
                () -> assertThatCode(() -> createWithDescription("가".repeat(255))).doesNotThrowAnyException(),
                () -> assertThatThrownBy(() -> createWithDescription("가".repeat(256)))
                    .isInstanceOf(BaseException.class)
                    .hasMessageContaining("알림 템플릿 설명은 최대 255자까지 가능합니다.")
            );
        }

        @DisplayName("제목 템플릿이 null이면 템플릿을 만들 수 없다")
        @Test
        void rejectNullTitleTemplate() {
            // when & then
            assertThatThrownBy(() -> create(NotificationType.NOTICE_PUBLISHED, null, "{noticeTitle}"))
                .isInstanceOf(BaseNullPointerException.class)
                .hasMessageContaining("알림 제목 템플릿은 null일 수 없습니다.");
        }

        @DisplayName("본문 템플릿이 공백만이면 서버 오류로 분류한 예외를 던진다")
        @Test
        void rejectBlankBodyTemplate() {
            // when & then
            assertThatThrownBy(() -> create(NotificationType.NOTICE_PUBLISHED, "공지가 도착했어요.", "   "))
                .isInstanceOfSatisfying(BaseException.class, exception ->
                    assertThat(exception.getStatusCode()).isEqualTo(500))
                .hasMessageContaining("알림 본문 템플릿은 공백만 입력할 수 없습니다.");
        }

        @DisplayName("종류가 선언하지 않은 변수를 쓰면 종류와 변수 이름을 담은 예외를 던진다")
        @Test
        void rejectUndeclaredVariable() {
            // when & then
            assertThatThrownBy(() -> create(NotificationType.NOTICE_PUBLISHED, "{nickname}님의 공지", "{noticeTitle}"))
                .isInstanceOfSatisfying(BaseException.class, exception ->
                    assertThat(exception.getStatusCode()).isEqualTo(500))
                .hasMessageContaining("선언되지 않은 변수가 있습니다.")
                .hasMessageContaining("NOTICE_PUBLISHED")
                .hasMessageContaining("nickname");
        }

        @DisplayName("선언된 변수를 쓰지 않는 고정 문구로도 템플릿을 만들 수 있다")
        @Test
        void allowTemplateWithoutVariables() {
            // when & then
            assertThatCode(() -> create(NotificationType.GUEST_BOOK_CARD_WRITTEN, "새 방명록이 도착했어요", "확인해 보세요"))
                .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("렌더링")
    class Rendering {

        @DisplayName("방명록 작성 템플릿에 닉네임을 치환해 제목을 만들고 본문은 고정 문구다")
        @Test
        void renderGuestBookCardWritten() {
            // given
            NotificationTemplate template = createGuestBookCardWritten();

            // when
            NotificationContent content = template.render(Map.of("nickname", "레오"));

            // then
            assertAll(
                () -> assertThat(content.title()).isEqualTo("레오님이 방명록을 남겼어요"),
                () -> assertThat(content.body()).isEqualTo("방명록에서 확인해 보세요")
            );
        }

        @DisplayName("공지 등록 템플릿에 공지 제목을 치환해 본문을 만들고 제목은 고정 문구다")
        @Test
        void renderNoticePublished() {
            // given
            NotificationTemplate template = createNoticePublished();

            // when
            NotificationContent content = template.render(Map.of("noticeTitle", "11월 정기 점검 안내"));

            // then
            assertAll(
                () -> assertThat(content.title()).isEqualTo("공지가 도착했어요."),
                () -> assertThat(content.body()).isEqualTo("11월 정기 점검 안내")
            );
        }

        @DisplayName("변수 값 안에 있는 자리표시자 형태의 문자열은 치환하지 않고 그대로 둔다")
        @Test
        void doNotSubstituteInsideValues() {
            // given
            NotificationTemplate template =
                create(NotificationType.GUEST_BOOK_CARD_WRITTEN, "{nickname}님이 방명록을 남겼어요", "{nickname}");

            // when
            NotificationContent content = template.render(Map.of("nickname", "$1 \\ {nickname}"));

            // then
            assertAll(
                () -> assertThat(content.title()).isEqualTo("$1 \\ {nickname}님이 방명록을 남겼어요"),
                () -> assertThat(content.body()).isEqualTo("$1 \\ {nickname}")
            );
        }

        @DisplayName("복합 이모지와 줄바꿈이 담긴 값도 그대로 치환한다")
        @Test
        void renderEmojiAndLineBreak() {
            // given
            NotificationTemplate template = createNoticePublished();
            String noticeTitle = "첫 줄\n👨‍👩‍👧‍👦 둘째 줄";

            // when
            NotificationContent content = template.render(Map.of("noticeTitle", noticeTitle));

            // then
            assertThat(content.body()).isEqualTo(noticeTitle);
        }

        @DisplayName("선언된 변수가 빠지면 서버 오류로 분류한 예외를 던진다")
        @Test
        void rejectMissingVariable() {
            // given
            NotificationTemplate template = createGuestBookCardWritten();

            // when & then
            assertThatThrownBy(() -> template.render(Map.of()))
                .isInstanceOfSatisfying(BaseException.class, exception ->
                    assertThat(exception.getStatusCode()).isEqualTo(500))
                .hasMessageContaining("알림 템플릿 변수가 선언과 다릅니다.");
        }

        @DisplayName("선언되지 않은 변수를 넘기면 예외를 던진다")
        @Test
        void rejectExtraVariable() {
            // given
            NotificationTemplate template = createNoticePublished();

            // when & then
            assertThatThrownBy(() -> template.render(Map.of("noticeTitle", "공지", "nickname", "레오")))
                .isInstanceOf(BaseException.class)
                .hasMessageContaining("알림 템플릿 변수가 선언과 다릅니다.");
        }

        @DisplayName("변수 값이 null이면 \"null\"로 렌더링하지 않고 예외를 던진다")
        @Test
        void rejectNullVariableValue() {
            // given
            NotificationTemplate template = createGuestBookCardWritten();
            Map<String, String> variables = new HashMap<>();
            variables.put("nickname", null);

            // when & then
            assertThatThrownBy(() -> template.render(variables))
                .isInstanceOf(BaseException.class)
                .hasMessageContaining("알림 템플릿 변수 값은 null일 수 없습니다.")
                .hasMessageContaining("nickname");
        }

        @DisplayName("변수 Map이 null이면 예외를 던진다")
        @Test
        void rejectNullVariables() {
            // given
            NotificationTemplate template = createNoticePublished();

            // when & then
            assertThatThrownBy(() -> template.render(null))
                .isInstanceOf(BaseNullPointerException.class)
                .hasMessageContaining("알림 템플릿 변수는 null일 수 없습니다.");
        }

        /**
         * 시드는 SQL로 들어가 생성자 검증을 거치지 않는다. DB에서 읽은 템플릿에 선언되지 않은 변수가 있는 상황을 재현한다.
         */
        @DisplayName("DB에서 읽은 템플릿에 선언되지 않은 변수가 있으면 렌더링 단계에서 예외를 던진다")
        @Test
        void rejectUndeclaredVariableLoadedFromDatabase() {
            // given
            NotificationTemplate template = createNoticePublished();
            ReflectionTestUtils.setField(template, "bodyTemplate", "{noticeTitle} - {author}");

            // when & then
            assertThatThrownBy(() -> template.render(Map.of("noticeTitle", "공지")))
                .isInstanceOf(BaseException.class)
                .hasMessageContaining("선언되지 않은 변수가 있습니다.")
                .hasMessageContaining("author");
        }
    }
}
