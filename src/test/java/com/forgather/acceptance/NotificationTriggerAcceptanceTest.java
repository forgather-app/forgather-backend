package com.forgather.acceptance;

import static com.forgather.back_office.auth.session.SessionConstants.SESSION_COOKIE_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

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
import com.forgather.domain.notification.repository.NotificationRepository;
import com.forgather.fixture.AdminUserFixture;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.NotificationFixture;
import com.forgather.global.auth.util.JwtTokenProvider;

import io.restassured.http.ContentType;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.restassured.path.json.JsonPath;

/**
 * 공지를 등록하는 것만으로는 알림이 쌓이지 않고, 공지를 삭제하면 그 공지를 가리키는 알림이 알림함에서 빠지는 흐름을 검증한다.
 * 관리자가 직접 보내는 알림은 AdminNotificationAcceptanceTest에서 검증한다.
 */
@DisplayName("인수 테스트: 알림 생성 트리거")
@AutoConfigureMockMvc
class NotificationTriggerAcceptanceTest extends AcceptanceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private AdminUserRepository adminUserRepository;

    @Autowired
    private SessionManager sessionManager;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private Host host;
    private Host otherHost;
    private String hostAccessToken;
    private String otherHostAccessToken;
    private String adminSessionId;

    @BeforeEach
    void setUpMockMvc() {
        RestAssuredMockMvc.mockMvc(mockMvc);
        host = hostRepository.save(HostFixture.createHost());
        otherHost = hostRepository.save(HostFixture.createHost());
        hostAccessToken = jwtTokenProvider.generateAccessToken(host.getId());
        otherHostAccessToken = jwtTokenProvider.generateAccessToken(otherHost.getId());
        AdminUser admin = adminUserRepository.save(AdminUserFixture.createAdminUser("공지 관리자"));
        adminSessionId = sessionManager.createSession(admin.getId(), admin.getUsername()).getSessionId().getValue();
    }

    private long registerNotice(String title) {
        return RestAssuredMockMvc.given()
            .postProcessors(withCookie(SESSION_COOKIE_NAME, adminSessionId))
            .contentType(ContentType.JSON)
            .body(new RegisterNoticeRequest(title, "공지 본문", null))
            .when()
            .post("/admin/notices")
            .then()
            .statusCode(HttpStatus.CREATED.value())
            .extract()
            .jsonPath()
            .getLong("id");
    }

    /**
     * 두 호스트의 알림함에 이 공지를 가리키는 알림이 한 건씩 있는 상태를 만든다.
     * 공지를 가리키는 알림을 만드는 API가 지금은 없으므로 알림을 직접 저장한다.
     */
    private void saveNoticeNotifications(long noticeId) {
        notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(host, noticeId));
        notificationRepository.save(NotificationFixture.createNoticeNotificationWithHost(otherHost, noticeId));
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

    @DisplayName("운영자가 공지를 삭제하면 그 공지를 가리키는 알림이 모든 호스트의 알림함과 미읽음 개수에서 빠진다")
    @Test
    void hideNoticeNotificationWhenNoticeDeleted() {
        // given
        long noticeId = registerNotice("11월 정기 점검 안내");
        saveNoticeNotifications(noticeId);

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
