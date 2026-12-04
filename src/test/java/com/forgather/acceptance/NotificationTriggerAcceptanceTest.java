package com.forgather.acceptance;

import static com.forgather.back_office.auth.session.SessionConstants.SESSION_COOKIE_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;

import com.forgather.back_office.auth.session.SessionManager;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.repository.AdminUserRepository;
import com.forgather.domain.guestbook.dto.WriteGuestBookCardRequest;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.notification.event.NotificationBroadcastRequestedEvent;
import com.forgather.domain.space.model.Space;
import com.forgather.domain.space.model.SpaceHost;
import com.forgather.domain.space.repository.SpaceHostRepository;
import com.forgather.domain.space.repository.SpaceRepository;
import com.forgather.fixture.AdminUserFixture;
import com.forgather.fixture.HostFixture;
import com.forgather.fixture.NotificationBroadcastCommandFixture;
import com.forgather.fixture.SpaceFixture;
import com.forgather.global.auth.util.JwtTokenProvider;

import io.restassured.http.ContentType;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.restassured.path.json.JsonPath;

/**
 * 방명록 작성 API가 호스트 알림함에 알림을 쌓는 흐름과, 공지 알림이 등록만으로는 쌓이지 않고 보낸 뒤에만 쌓이는 흐름을 검증한다.
 * 사진 없는 방명록만 작성해 파일 저장소를 호출하지 않는다.
 */
@DisplayName("인수 테스트: 알림 생성 트리거")
@AutoConfigureMockMvc
class NotificationTriggerAcceptanceTest extends AcceptanceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private SpaceRepository spaceRepository;

    @Autowired
    private SpaceHostRepository spaceHostRepository;

    @Autowired
    private AdminUserRepository adminUserRepository;

    @Autowired
    private SessionManager sessionManager;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    private Space space;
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
        space = spaceRepository.save(SpaceFixture.createSpaceWithCode("spacecode1"));
        spaceHostRepository.save(new SpaceHost(space, host));
        AdminUser admin = adminUserRepository.save(AdminUserFixture.createAdminUser("공지 관리자"));
        adminSessionId = sessionManager.createSession(admin.getId(), admin.getUsername()).getSessionId().getValue();
    }

    private void writeGuestBookCard(String nickname, String message) {
        RestAssuredMockMvc.given()
            .contentType(ContentType.JSON)
            .body(new WriteGuestBookCardRequest(nickname, message, List.of()))
            .when()
            .post("/spaces/%s/guestbook".formatted(space.getCode()))
            .then()
            .statusCode(HttpStatus.CREATED.value());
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

    /**
     * 공지 알림 수동 발송 API가 생기기 전까지, 관리자가 고른 공지의 알림을 보낸 상태를 이벤트 발행으로 만든다.
     * 트랜잭션 밖에서 발행하므로 리스너가 즉시 알림을 만든다.
     */
    private void sendNoticeNotification(long noticeId, String noticeTitle) {
        eventPublisher.publishEvent(new NotificationBroadcastRequestedEvent(
            NotificationBroadcastCommandFixture.createNoticeCommand(noticeId, noticeTitle)));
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

    @DisplayName("방문객이 방명록을 남기면 스페이스 호스트의 알림함에만 방명록 알림이 쌓인다")
    @Test
    void guestBookCardWrittenNotification() {
        // when
        writeGuestBookCard("레오", "전시 잘 봤어요");

        // then
        JsonPath hostNotifications = getNotifications(hostAccessToken);
        assertAll(
            () -> assertThat(hostNotifications.getList("data.notifications")).hasSize(1),
            () -> assertThat(hostNotifications.getString("data.notifications[0].type"))
                .isEqualTo("GUEST_BOOK_CARD_WRITTEN"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].title"))
                .isEqualTo("레오님이 방명록을 남겼어요"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].body"))
                .isEqualTo("방명록에서 확인해 보세요"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetType")).isEqualTo("GUEST_BOOK"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetKey"))
                .isEqualTo(space.getCode()),
            () -> assertThat(hostNotifications.getString("data.notifications[0].readAt")).isNull(),
            () -> assertThat(getUnreadCount(hostAccessToken)).isEqualTo(1),
            () -> assertThat(getUnreadCount(otherHostAccessToken)).isZero()
        );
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

    @DisplayName("공지 알림을 보내면 모든 호스트의 알림함에 공지 알림이 쌓인다")
    @Test
    void noticePublishedNotification() {
        // given
        long noticeId = registerNotice("11월 정기 점검 안내");

        // when
        sendNoticeNotification(noticeId, "11월 정기 점검 안내");

        // then
        JsonPath hostNotifications = getNotifications(hostAccessToken);
        JsonPath otherHostNotifications = getNotifications(otherHostAccessToken);
        assertAll(
            () -> assertThat(hostNotifications.getString("data.notifications[0].type")).isEqualTo("NOTICE_PUBLISHED"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].title")).isEqualTo("공지가 도착했어요."),
            () -> assertThat(hostNotifications.getString("data.notifications[0].body")).isEqualTo("11월 정기 점검 안내"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetType")).isEqualTo("NOTICE"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetKey"))
                .isEqualTo(String.valueOf(noticeId)),
            () -> assertThat(otherHostNotifications.getList("data.notifications")).hasSize(1),
            () -> assertThat(getUnreadCount(hostAccessToken)).isEqualTo(1),
            () -> assertThat(getUnreadCount(otherHostAccessToken)).isEqualTo(1)
        );
    }

    @DisplayName("운영자가 공지를 삭제하면 공지 알림이 알림함과 미읽음 개수에서 빠지고 방명록 알림은 남는다")
    @Test
    void hideNoticeNotificationWhenNoticeDeleted() {
        // given
        writeGuestBookCard("레오", "전시 잘 봤어요");
        long noticeId = registerNotice("11월 정기 점검 안내");
        sendNoticeNotification(noticeId, "11월 정기 점검 안내");

        // when
        deleteNotice(noticeId);

        // then
        JsonPath hostNotifications = getNotifications(hostAccessToken);
        assertAll(
            () -> assertThat(hostNotifications.getList("data.notifications.type", String.class))
                .containsExactly("GUEST_BOOK_CARD_WRITTEN"),
            () -> assertThat(getUnreadCount(hostAccessToken)).isEqualTo(1),
            () -> assertThat(getNotifications(otherHostAccessToken).getList("data.notifications")).isEmpty(),
            () -> assertThat(getUnreadCount(otherHostAccessToken)).isZero()
        );
    }
}
