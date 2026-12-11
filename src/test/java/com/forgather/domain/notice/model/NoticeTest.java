package com.forgather.domain.notice.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.forgather.global.exception.BaseException;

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

    @DisplayName("유효하지 않은 수정은 제목과 본문, 중요 여부를 모두 원래 값으로 보존한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("invalidNotices")
    void rejectInvalidUpdateWithoutChangingNotice(String title, String body) {
        // given
        Notice notice = new Notice("원래 제목", "원래 본문", false);

        // when
        assertThatThrownBy(() -> notice.update(title, body, true))
            .isInstanceOf(BaseException.class)
            .satisfies(exception -> assertThat(((BaseException) exception).getStatusCode()).isEqualTo(400));

        // then
        assertThat(notice.getTitle()).isEqualTo("원래 제목");
        assertThat(notice.getBody()).isEqualTo("원래 본문");
        assertThat(notice.isImportant()).isFalse();
    }

    @DisplayName("유효한 최종 제목과 본문으로 공지를 수정한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("maximumNotices")
    void updateNotice(String title, String body) {
        // given
        Notice notice = new Notice("원래 제목", "원래 본문");

        // when
        notice.update(title, body, false);

        // then
        assertThat(notice.getTitle()).isEqualTo(title);
        assertThat(notice.getBody()).isEqualTo(body);
    }

    @DisplayName("중요 여부를 지정하지 않고 생성한 공지는 중요 공지가 아니다")
    @Test
    void createNoticeWithoutImportance() {
        // given
        // when
        Notice notice = new Notice("제목", "본문");

        // then
        assertThat(notice.isImportant()).isFalse();
    }

    @DisplayName("중요 여부를 지정해 생성한 공지는 지정한 값을 가진다")
    @ParameterizedTest(name = "[{index}] isImportant: {0}")
    @CsvSource({"true", "false"})
    void createNoticeWithImportance(boolean isImportant) {
        // given
        // when
        Notice notice = new Notice("제목", "본문", isImportant);

        // then
        assertThat(notice.isImportant()).isEqualTo(isImportant);
    }

    @DisplayName("수정으로 중요 공지를 지정하거나 해제한다")
    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource({"false, true", "true, false", "true, true", "false, false"})
    void updateImportance(boolean before, boolean after) {
        // given
        Notice notice = new Notice("원래 제목", "원래 본문", before);

        // when
        notice.update("원래 제목", "원래 본문", after);

        // then
        assertThat(notice.isImportant()).isEqualTo(after);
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

    static Stream<Arguments> maximumNotices() {
        return Stream.of(
            Arguments.of("가".repeat(100), "나".repeat(10000)),
            Arguments.of("👨‍👩‍👧‍👦".repeat(100), "👨‍👩‍👧‍👦".repeat(10000))
        );
    }
}
