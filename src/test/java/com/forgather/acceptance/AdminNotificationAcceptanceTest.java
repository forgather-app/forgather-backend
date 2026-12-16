package com.forgather.acceptance;

import static com.forgather.back_office.auth.session.SessionConstants.SESSION_COOKIE_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import com.forgather.back_office.auth.session.SessionManager;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.repository.AdminUserRepository;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.fixture.AdminUserFixture;
import com.forgather.fixture.HostFixture;
import com.forgather.global.auth.util.JwtTokenProvider;

import io.restassured.http.ContentType;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.restassured.module.mockmvc.specification.MockMvcRequestSpecification;
import io.restassured.path.json.JsonPath;

/**
 * 관리자가 백오피스에서 알림을 보내면 호스트의 알림함에 쌓이고 발송 이력으로 조회되는 흐름을 검증한다.
 */
@DisplayName("인수 테스트: 관리자 알림 발송")
@AutoConfigureMockMvc
class AdminNotificationAcceptanceTest extends AcceptanceTest {

    private static final String TITLE = "12월 정기 점검 안내";
    private static final String BODY = "12월 10일 새벽 2시부터 4시까지 서비스를 이용할 수 없어요.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminUserRepository adminUserRepository;

    @Autowired
    private SessionManager sessionManager;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private AdminUser admin;
    private String sessionId;
    private String hostAccessToken;
    private String otherHostAccessToken;

    @BeforeEach
    void setUpMockMvc() {
        RestAssuredMockMvc.mockMvc(mockMvc);
        admin = adminUserRepository.save(AdminUserFixture.createAdminUser("알림 관리자"));
        sessionId = sessionManager.createSession(admin.getId(), admin.getUsername()).getSessionId().getValue();
        Host host = hostRepository.save(HostFixture.createHost());
        Host otherHost = hostRepository.save(HostFixture.createHost());
        hostAccessToken = jwtTokenProvider.generateAccessToken(host.getId());
        otherHostAccessToken = jwtTokenProvider.generateAccessToken(otherHost.getId());
    }

    private MockMvcRequestSpecification givenWithSession() {
        return RestAssuredMockMvc.given().postProcessors(withCookie(SESSION_COOKIE_NAME, sessionId));
    }

    private static Map<String, Object> request(String title, String body, String targetType, String link) {
        Map<String, Object> request = new HashMap<>();
        request.put("title", title);
        request.put("body", body);
        request.put("targetType", targetType);
        request.put("link", link);
        return request;
    }

    private JsonPath send(Map<String, Object> request) {
        return givenWithSession().contentType(ContentType.JSON).body(request)
            .post("/admin/notifications")
            .then().statusCode(200)
            .extract().jsonPath();
    }

    private JsonPath getNotifications(String accessToken) {
        return RestAssuredMockMvc.given().postProcessors(withAccessToken(accessToken))
            .get("/notifications")
            .then().statusCode(200)
            .extract().jsonPath();
    }

    private long getUnreadCount(String accessToken) {
        return RestAssuredMockMvc.given().postProcessors(withAccessToken(accessToken))
            .get("/notifications/unread-count")
            .then().statusCode(200)
            .extract().jsonPath().getLong("data.unreadCount");
    }

    private JsonPath getBroadcasts() {
        return givenWithSession().queryParam("page", 1).get("/admin/notifications")
            .then().statusCode(200)
            .extract().jsonPath();
    }

    @DisplayName("관리자가 알림을 보내면 모든 호스트의 알림함에 관리자가 쓴 제목·본문·분류·링크의 알림이 쌓인다")
    @Test
    void sendNotification() {
        // when
        JsonPath response = send(request(TITLE, BODY, "NOTICE", "https://forgather.app/notices/7"));

        // then
        JsonPath hostNotifications = getNotifications(hostAccessToken);
        assertAll(
            () -> assertThat(response.getLong("id")).isPositive(),
            () -> assertThat(response.getInt("createdCount")).isEqualTo(2),
            () -> assertThat(response.getString("adminName")).isEqualTo(admin.getUsername()),
            () -> assertThat(hostNotifications.getList("data.notifications")).hasSize(1),
            () -> assertThat(hostNotifications.getString("data.notifications[0].type")).isEqualTo("ADMIN_MESSAGE"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].title")).isEqualTo(TITLE),
            () -> assertThat(hostNotifications.getString("data.notifications[0].body")).isEqualTo(BODY),
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetType")).isEqualTo("NOTICE"),
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetKey")).isNull(),
            () -> assertThat(hostNotifications.getString("data.notifications[0].link"))
                .isEqualTo("https://forgather.app/notices/7"),
            () -> assertThat(getNotifications(otherHostAccessToken).getList("data.notifications")).hasSize(1),
            () -> assertThat(getUnreadCount(hostAccessToken)).isEqualTo(1),
            () -> assertThat(getUnreadCount(otherHostAccessToken)).isEqualTo(1)
        );
    }

    @DisplayName("분류와 링크 없이 보낸 알림은 알림함에서 분류와 링크가 null로 내려간다")
    @Test
    void sendWithoutTargetTypeAndLink() {
        // when
        send(request(TITLE, BODY, null, null));

        // then
        JsonPath hostNotifications = getNotifications(hostAccessToken);
        assertAll(
            () -> assertThat(hostNotifications.getString("data.notifications[0].targetType")).isNull(),
            () -> assertThat(hostNotifications.getString("data.notifications[0].link")).isNull()
        );
    }

    @DisplayName("링크는 https://로 시작하는 주소를 받는다")
    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"https://example.com/event?id=1", "https://forgather.app/notices/7"})
    void acceptValidLink(String link) {
        // when
        send(request(TITLE, BODY, null, link));

        // then
        assertThat(getNotifications(hostAccessToken).getString("data.notifications[0].link")).isEqualTo(link);
    }

    @DisplayName("제목·본문·분류·링크가 규칙에 맞지 않으면 400을 반환하고 알림과 발송 이력을 만들지 않는다")
    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("invalidRequests")
    void rejectInvalidRequest(String description, Map<String, Object> request) {
        // when
        givenWithSession().contentType(ContentType.JSON).body(request).post("/admin/notifications")
            .then().statusCode(400);

        // then
        assertAll(
            () -> assertThat(getNotifications(hostAccessToken).getList("data.notifications")).isEmpty(),
            () -> assertThat(getBroadcasts().getLong("totalCount")).isZero()
        );
    }

    static Stream<Arguments> invalidRequests() {
        return Stream.of(
            Arguments.of("제목 없음", request(null, BODY, null, null)),
            Arguments.of("제목 공백", request(" \n\t", BODY, null, null)),
            Arguments.of("제목 101자", request("가".repeat(101), BODY, null, null)),
            Arguments.of("본문 없음", request(TITLE, null, null, null)),
            Arguments.of("본문 공백", request(TITLE, "  ", null, null)),
            Arguments.of("본문 501자", request(TITLE, "가".repeat(501), null, null)),
            Arguments.of("모르는 분류", request(TITLE, BODY, "ETC", null)),
            Arguments.of("http 링크", request(TITLE, BODY, null, "http://example.com")),
            Arguments.of("스킴 없는 링크", request(TITLE, BODY, null, "example.com/event")),
            Arguments.of("//로 시작하는 링크", request(TITLE, BODY, null, "//example.com")),
            Arguments.of("내부 경로 링크", request(TITLE, BODY, null, "/notices/7")),
            Arguments.of("https://만 있는 링크", request(TITLE, BODY, null, "https://")),
            Arguments.of("javascript 링크", request(TITLE, BODY, null, "javascript:alert(1)")),
            Arguments.of("공백이 있는 링크", request(TITLE, BODY, null, "https://example.com/a b")),
            Arguments.of("빈 링크", request(TITLE, BODY, null, "")),
            Arguments.of("1001자 링크", request(TITLE, BODY, null, "https://example.com/" + "a".repeat(981)))
        );
    }

    @DisplayName("관리자 세션이 없거나 호스트 토큰만 있으면 알림 발송과 발송 이력 조회는 401이다")
    @Test
    void rejectWithoutAdminSession() {
        // when & then
        assertAll(
            () -> RestAssuredMockMvc.given().contentType(ContentType.JSON).body(request(TITLE, BODY, null, null))
                .post("/admin/notifications").then().statusCode(401),
            () -> RestAssuredMockMvc.given().postProcessors(withAccessToken(hostAccessToken))
                .contentType(ContentType.JSON).body(request(TITLE, BODY, null, null))
                .post("/admin/notifications").then().statusCode(401),
            () -> RestAssuredMockMvc.given().get("/admin/notifications").then().statusCode(401),
            () -> assertThat(getNotifications(hostAccessToken).getList("data.notifications")).isEmpty()
        );
    }

    @DisplayName("발송 이력은 최근에 보낸 순서로 내용과 발송 건수, 발송한 관리자와 함께 조회된다")
    @Test
    void getBroadcastsLatestFirst() {
        // given
        send(request("첫 번째 알림", BODY, null, null));
        send(request("두 번째 알림", BODY, "EXTERNAL", "https://example.com/event"));

        // when
        JsonPath response = getBroadcasts();

        // then
        assertAll(
            () -> assertThat(response.getLong("totalCount")).isEqualTo(2),
            () -> assertThat(response.getInt("currentPage")).isEqualTo(1),
            () -> assertThat(response.getList("broadcasts.title", String.class))
                .containsExactly("두 번째 알림", "첫 번째 알림"),
            () -> assertThat(response.getString("broadcasts[0].body")).isEqualTo(BODY),
            () -> assertThat(response.getString("broadcasts[0].targetType")).isEqualTo("EXTERNAL"),
            () -> assertThat(response.getString("broadcasts[0].link")).isEqualTo("https://example.com/event"),
            () -> assertThat(response.getInt("broadcasts[0].createdCount")).isEqualTo(2),
            () -> assertThat(response.getString("broadcasts[0].adminName")).isEqualTo(admin.getUsername()),
            () -> assertThat(response.getString("broadcasts[0].createdAt")).isNotNull(),
            () -> assertThat(response.getString("broadcasts[1].targetType")).isNull(),
            () -> assertThat(response.getString("broadcasts[1].link")).isNull()
        );
    }
}
