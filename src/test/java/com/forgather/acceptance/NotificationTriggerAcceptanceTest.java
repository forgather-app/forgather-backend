package com.forgather.acceptance;

import static com.forgather.back_office.auth.session.SessionConstants.SESSION_COOKIE_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;

import com.forgather.back_office.auth.session.SessionManager;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.repository.AdminUserRepository;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.fixture.AdminUserFixture;
import com.forgather.fixture.HostFixture;
import com.forgather.global.auth.util.JwtTokenProvider;

import io.restassured.http.ContentType;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.restassured.path.json.JsonPath;

/**
 * 공지 알림이 등록만으로는 쌓이지 않고 관리자가 공지 알림 발송 API를 호출한 뒤에만 쌓이는 흐름을 검증한다.
 */
@DisplayName("인수 테스트: 알림 생성 트리거")
@AutoConfigureMockMvc
class NotificationTriggerAcceptanceTest extends AcceptanceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private AdminUserRepository adminUserRepository;

    @Autowired
    private SessionManager sessionManager;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String hostAccessToken;
    private String otherHostAccessToken;
    private String adminSessionId;

    @BeforeEach
    void setUpMockMvc() {
        RestAssuredMockMvc.mockMvc(mockMvc);
        Host host = hostRepository.save(HostFixture.createHost());
        Host otherHost = hostRepository.save(HostFixture.createHost());
        hostAccessToken = jwtTokenProvider.generateAccessToken(host.getId());
        otherHostAccessToken = jwtTokenProvider.generateAccessToken(otherHost.getId());
        AdminUser admin = adminUserRepository.save(AdminUserFixture.createAdminUser("공지 관리자"));
        adminSessionId = sessionManager.createSession(admin.getId(), admin.getUsername()).getSessionId().getValue();
    }

    private long registerNotice(String title) {
        return RestAssuredMockMvc.given()
            .postProcessors(withCookie(SESSION_COOKIE_NAME, adminSessionId))
            .contentType(ContentType.JSON)
            .body(new RegisterNoticeRequest(title, "공지 본문"))
            .when()
            .post("/admin/notices")
            .then()
            .statusCode(HttpStatus.CREATED.value())
            .extract()
            .jsonPath()
            .getLong("id");
    }

    private void sendNoticeNotification(long noticeId, String title, String body) {
        RestAssuredMockMvc.given()
            .postProcessors(withCookie(SESSION_COOKIE_NAME, adminSessionId))
            .contentType(ContentType.JSON)
            .body(Map.of("title", title, "body", body))
            .when()
            .post("/admin/notices/{id}/notifications", noticeId)
            .then()
            .statusCode(HttpStatus.OK.value());
    }

    private void deleteNotice(long noticeId) {
        RestAssuredMockMvc.given()
            .postProcessors(withCookie(SESSION_COOKIE_NAME, adminSessionId))
            .when()
            .delete("/admin/notices/{id}", noticeId)
            .then()
            .statusCode(HttpStatus.NO_CONTENT.value());
    }

    private JsonPath getNotifications(String accessToken) {
        return RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(accessToken))
            .when()
            .get("/notifications")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .jsonPath();
    }

    private long getUnreadCount(String accessToken) {
        return RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(accessToken))
            .when()
            .get("/notifications/unread-count")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .jsonPath()
            .getLong("data.unreadCount");
    }

    @DisplayName("운영자가 공지를 등록해도 호스트의 알림함에 공지 알림이 쌓이지 않는다")
    @Test
    void noNotificationWhenNoticeRegistered() {
        // when
        registerNotice("11월 정기 점검 안내");

        // then
        assertAll(
            () -> assertThat(getNotifications(hostAccessToken).getList("data.notifications")).isEmpty(),
            () -> assertThat(getNotifications(otherHostAccessToken).getList("data.notifications")).isEmpty(),
            () -> assertThat(getUnreadCount(hostAccessToken)).isZero(),
            () -> assertThat(getUnreadCount(otherHostAccessToken)).isZero()
        );
    }

    @DisplayName("운영자가 공지 알림을 보내면 모든 호스트의 알림함에 운영자가 쓴 제목·본문의 공지 알림이 쌓인다")
    @Test
    void noticePublishedNotification() {
        // given
        long noticeId = registerNotice("11월 정기 점검 안내");

        // when
        sendNoticeNotification(noticeId, "점검 안내", "새벽 2시부터 4시까지 서비스를 이용할 수 없어요.");

        // then
        JsonPath hostNotifications = getNotifications(hostAccessToken);
        JsonPath otherHostNotifications = getNotifications(otherHostAccessToken);
        assertAll(
            () -> assertThat(hostNotifications.getString("data.notifications[0].type")).isEqualTo("NOTICE_PUBLISHED"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].title")).isEqualTo("점검 안내"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].body"))
                .isEqualTo("새벽 2시부터 4시까지 서비스를 이용할 수 없어요."),
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetType")).isEqualTo("NOTICE"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetKey"))
                .isEqualTo(String.valueOf(noticeId)),
            () -> assertThat(otherHostNotifications.getList("data.notifications")).hasSize(1),
            () -> assertThat(getUnreadCount(hostAccessToken)).isEqualTo(1),
            () -> assertThat(getUnreadCount(otherHostAccessToken)).isEqualTo(1)
        );
    }

    @DisplayName("운영자가 공지를 삭제하면 공지 알림이 모든 호스트의 알림함과 미읽음 개수에서 빠진다")
    @Test
    void hideNoticeNotificationWhenNoticeDeleted() {
        // given
        long noticeId = registerNotice("11월 정기 점검 안내");
        sendNoticeNotification(noticeId, "점검 안내", "본문");

        // when
        deleteNotice(noticeId);

        // then
        assertAll(
            () -> assertThat(getNotifications(hostAccessToken).getList("data.notifications")).isEmpty(),
            () -> assertThat(getUnreadCount(hostAccessToken)).isZero(),
            () -> assertThat(getNotifications(otherHostAccessToken).getList("data.notifications")).isEmpty(),
            () -> assertThat(getUnreadCount(otherHostAccessToken)).isZero()
        );
    }
}
