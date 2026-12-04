package com.forgather.domain.notice.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

class NoticeTest {

    @DisplayName("필수값이 없거나 표시 글자 제한을 넘으면 공지를 생성할 수 없다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("invalidNotices")
    void rejectInvalidNotice(String title, String body) {
        // given
        // when & then
        assertThatThrownBy(() -> new Notice(title, body))
            .isInstanceOf(BaseException.class)
            .satisfies(exception -> assertThat(((BaseException) exception).getStatusCode()).isEqualTo(400));
    }

    @DisplayName("유효하지 않은 수정은 제목과 본문을 모두 원래 값으로 보존한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("invalidNotices")
    void rejectInvalidUpdateWithoutChangingNotice(String title, String body) {
        // given
        Notice notice = new Notice("원래 제목", "원래 본문");

        // when
        assertThatThrownBy(() -> notice.update(title, body))
            .isInstanceOf(BaseException.class)
            .satisfies(exception -> assertThat(((BaseException) exception).getStatusCode()).isEqualTo(400));

        // then
        assertThat(notice.getTitle()).isEqualTo("원래 제목");
        assertThat(notice.getBody()).isEqualTo("원래 본문");
    }

    @DisplayName("유효한 최종 제목과 본문으로 공지를 수정한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("maximumNotices")
    void updateNotice(String title, String body) {
        // given
        Notice notice = new Notice("원래 제목", "원래 본문");

        // when
        notice.update(title, body);

        // then
        assertThat(notice.getTitle()).isEqualTo(title);
        assertThat(notice.getBody()).isEqualTo(body);
    }

    static Stream<Arguments> invalidNotices() {
        return Stream.of(
            Arguments.of(null, "본문"), Arguments.of("", "본문"), Arguments.of(" \n\t", "본문"),
            Arguments.of("제목", null), Arguments.of("제목", ""), Arguments.of("제목", " \n\t"),
            Arguments.of("가".repeat(101), "본문"), Arguments.of("제목", "나".repeat(10001)),
            Arguments.of("👨‍👩‍👧‍👦".repeat(101), "본문"), Arguments.of("제목", "👨‍👩‍👧‍👦".repeat(10001))
        );
    }

    @DisplayName("한글과 복합 이모지는 최대 표시 글자 수까지 공지를 생성할 수 있다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("maximumNotices")
    void acceptMaximumDisplayLength(String title, String body) {
        // given
        // when & then
        assertThatCode(() -> new Notice(title, body)).doesNotThrowAnyException();
    }

    @DisplayName("새로 만든 공지는 알림 발송 시각이 없다")
    @Test
    void newNoticeHasNoNotificationSentAt() {
        // given
        // when
        Notice notice = new Notice("공지 제목", "공지 본문");

        // then
        assertThat(notice.getNotificationSentAt()).isNull();
    }

    @DisplayName("알림 발송 시각을 다시 기록하면 이전 발송 시각을 덮어쓴다")
    @Test
    void markNotificationSentOverwritesPreviousSentAt() {
        // given
        Notice notice = new Notice("공지 제목", "공지 본문");
        LocalDateTime firstSentAt = LocalDateTime.of(2026, 12, 4, 10, 0);
        LocalDateTime resentAt = firstSentAt.plusDays(1);
        notice.markNotificationSent(firstSentAt);

        // when
        notice.markNotificationSent(resentAt);

        // then
        assertThat(notice.getNotificationSentAt()).isEqualTo(resentAt);
    }

    @DisplayName("알림 발송 시각이 null이면 기록할 수 없고 기존 발송 시각을 유지한다")
    @Test
    void rejectNullNotificationSentAt() {
        // given
        Notice notice = new Notice("공지 제목", "공지 본문");
        LocalDateTime sentAt = LocalDateTime.of(2026, 12, 4, 10, 0);
        notice.markNotificationSent(sentAt);

        // when
        assertThatThrownBy(() -> notice.markNotificationSent(null))
            .isInstanceOf(BaseNullPointerException.class);

        // then
        assertThat(notice.getNotificationSentAt()).isEqualTo(sentAt);
    }

    static Stream<Arguments> maximumNotices() {
        return Stream.of(
            Arguments.of("가".repeat(100), "나".repeat(10000)),
            Arguments.of("👨‍👩‍👧‍👦".repeat(100), "👨‍👩‍👧‍👦".repeat(10000))
        );
    }
}
