package com.forgather.acceptance;

import static com.forgather.back_office.auth.session.SessionConstants.SESSION_COOKIE_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import com.forgather.back_office.auth.session.SessionManager;
import com.forgather.back_office.dto.AdminNoticeDetailResponse;
import com.forgather.back_office.dto.AdminNoticeNotificationResponse;
import com.forgather.back_office.dto.AdminNoticeResponse;
import com.forgather.back_office.dto.RegisterNoticeRequest;
import com.forgather.back_office.dto.SendNoticeNotificationRequest;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.repository.AdminUserRepository;
import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.notice.model.Notice;
import com.forgather.domain.notice.repository.NoticeRepository;
import com.forgather.fixture.AdminUserFixture;
import com.forgather.fixture.HostFixture;
import com.forgather.global.auth.util.JwtTokenProvider;

import io.restassured.http.ContentType;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.restassured.module.mockmvc.response.ValidatableMockMvcResponse;
import io.restassured.module.mockmvc.specification.MockMvcRequestSpecification;
import io.restassured.path.json.JsonPath;

@AutoConfigureMockMvc
class AdminNoticeAcceptanceTest extends AcceptanceTest {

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

    @Autowired
    private NoticeRepository noticeRepository;

    private String sessionId;

    @BeforeEach
    void setUp() {
        AdminUser admin = adminUserRepository.save(AdminUserFixture.createAdminUser("공지 관리자"));
        sessionId = sessionManager.createSession(admin.getId(), admin.getUsername()).getSessionId().getValue();
        RestAssuredMockMvc.mockMvc(mockMvc);
    }

    @DisplayName("관리자가 공지를 생성하면 Location과 목록 및 상세 계약을 반환한다")
    @Test
    void createAndReadNoticeAsAdmin() {
        // given
        String body = "  첫 줄\n\n둘째 줄  \n<script>alert('공지')</script>";

        // when
        ValidatableMockMvcResponse creation = givenWithSession().contentType(ContentType.JSON)
            .body(new RegisterNoticeRequest("새 공지", body)).post("/admin/notices").then().statusCode(201);
        AdminNoticeDetailResponse created = creation.extract().as(AdminNoticeDetailResponse.class);
        AdminNoticeResponse list = givenWithSession().queryParam("page", 1).get("/admin/notices")
            .then().statusCode(200).extract().as(AdminNoticeResponse.class);
        AdminNoticeDetailResponse detail = givenWithSession().get("/admin/notices/{id}", created.id())
            .then().statusCode(200).extract().as(AdminNoticeDetailResponse.class);

        // then
        assertAll(
            () -> assertThat(created.id()).isNotNull(),
            () -> assertThat(creation.extract().header("Location")).isEqualTo("/admin/notices/" + created.id()),
            () -> assertThat(created.title()).isEqualTo("새 공지"),
            () -> assertThat(created.body()).isEqualTo(body),
            () -> assertThat(created.createdAt()).isNotNull(),
            () -> assertThat(list.currentPage()).isEqualTo(1),
            () -> assertThat(list.notices()).hasSize(1),
            () -> assertThat(list.notices().getFirst().title()).isEqualTo("새 공지"),
            () -> assertThat(list.notices().getFirst().createdAt()).isEqualTo(created.createdAt().plusNanos(500_000_000).truncatedTo(ChronoUnit.SECONDS)),
            () -> assertThat(detail.id()).isEqualTo(created.id()),
            () -> assertThat(detail.title()).isEqualTo("새 공지"),
            () -> assertThat(detail.body()).isEqualTo(body),
            () -> assertThat(detail.createdAt()).isEqualTo(list.notices().getFirst().createdAt())
        );
    }

    @DisplayName("관리자 공지 목록은 API로 전달한 페이지 크기와 정렬을 적용한다")
    @Test
    void getNoticesWithRequestedPagination() {
        // given
        for (String title : new String[]{"다", "가", "나"}) {
            givenWithSession().contentType(ContentType.JSON)
                .body(new RegisterNoticeRequest(title, "본문"))
                .post("/admin/notices").then().statusCode(201);
        }

        // when
        AdminNoticeResponse response = givenWithSession()
            .queryParam("page", 2).queryParam("size", 2).queryParam("sort", "title,asc")
            .get("/admin/notices").then().statusCode(200).extract().as(AdminNoticeResponse.class);

        // then
        assertAll(
            () -> assertThat(response.currentPage()).isEqualTo(2),
            () -> assertThat(response.pageSize()).isEqualTo(2),
            () -> assertThat(response.totalPages()).isEqualTo(2),
            () -> assertThat(response.notices()).extracting(notice -> notice.title()).containsExactly("다")
        );
    }

    @DisplayName("제목과 본문이 누락되거나 비어 있거나 제한을 넘으면 400을 반환한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("invalidRequests")
    void rejectInvalidRequest(Map<String, Object> body) {
        // given
        // when & then
        givenWithSession().contentType(ContentType.JSON).body(body).post("/admin/notices")
            .then().statusCode(400);
    }

    static Stream<Arguments> invalidRequests() {
        Stream.Builder<Arguments> requests = Stream.builder();
        for (String field : new String[]{"title", "body"}) {
            Map<String, Object> missing = new HashMap<>(Map.of("title", "제목", "body", "본문"));
            missing.remove(field);
            requests.add(Arguments.of(missing));
            for (String invalid : new String[]{null, "", " \n\t", "가".repeat(field.equals("title") ? 101 : 10001),
                "👨‍👩‍👧‍👦".repeat(field.equals("title") ? 101 : 10001)}) {
                Map<String, Object> request = new HashMap<>(Map.of("title", "제목", "body", "본문"));
                request.put(field, invalid);
                requests.add(Arguments.of(request));
            }
        }
        return requests.build();
    }

    @DisplayName("한글과 복합 이모지 최대 표시 글자 수의 요청은 201을 반환한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("maximumRequests")
    void acceptMaximumRequest(String title, String body) {
        // given
        // when & then
        givenWithSession().contentType(ContentType.JSON).body(new RegisterNoticeRequest(title, body))
            .post("/admin/notices").then().statusCode(201);
    }

    static Stream<Arguments> maximumRequests() {
        return Stream.of(Arguments.of("가".repeat(100), "나".repeat(10000)),
            Arguments.of("👨‍👩‍👧‍👦".repeat(100), "👨‍👩‍👧‍👦".repeat(10000)));
    }

    @DisplayName("관리자 세션이 없거나 잘못되었거나 HOST JWT만 있으면 모든 공지 API는 401이다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("unauthorizedRequests")
    void rejectUnauthorizedRequest(String method, String path, String authentication) {
        // given
        MockMvcRequestSpecification request = RestAssuredMockMvc.given().contentType(ContentType.JSON)
            .body(new RegisterNoticeRequest("제목", "본문"));
        if (authentication.equals("invalid")) {
            request.postProcessors(withCookie(SESSION_COOKIE_NAME, "invalid-session"));
        } else if (authentication.equals("host")) {
            Host host = hostRepository.save(HostFixture.createHost());
            request.postProcessors(withAccessToken(jwtTokenProvider.generateAccessToken(host.getId())));
        }

        // when & then
        request.request(method, path).then().statusCode(401);
    }

    static Stream<Arguments> unauthorizedRequests() {
        return Stream.of("none", "invalid", "host").flatMap(authentication -> Stream.of(
            Arguments.of("POST", "/admin/notices", authentication),
            Arguments.of("GET", "/admin/notices", authentication),
            Arguments.of("GET", "/admin/notices/1", authentication),
            Arguments.of("PUT", "/admin/notices/1", authentication),
            Arguments.of("DELETE", "/admin/notices/1", authentication),
            Arguments.of("POST", "/admin/notices/1/notifications", authentication)));
    }

    @DisplayName("없는 공지 상세를 요청하면 404를 반환한다")
    @Test
    void getMissingNotice() {
        // given
        // when & then
        givenWithSession().get("/admin/notices/999999").then().statusCode(404);
    }

    @DisplayName("공지 수정은 원문을 저장하고 작성일과 관리자 및 공개 목록 순서를 보존한다")
    @Test
    void updateNoticePreservesCreatedAtAndOrder() {
        // given
        Notice older = noticeRepository.save(new Notice("기존 제목", "기존 본문"));
        Notice newer = noticeRepository.save(new Notice("최신 공지", "최신 본문"));
        Notice before = noticeRepository.getByIdAndDeletedAtIsNullOrThrow(older.getId());
        List<Long> adminIds = givenWithSession().get("/admin/notices").then().statusCode(200)
            .extract().jsonPath().getList("notices.id", Long.class);
        List<Long> publicIds = RestAssuredMockMvc.given().get("/notices").then().statusCode(200)
            .extract().jsonPath().getList("data.notices.id", Long.class);
        String title = "  수정된 제목  ";
        String body = "  첫 줄\n\n수정 본문  \n<script>alert('공지')</script>";

        // when
        ValidatableMockMvcResponse response = givenWithSession().contentType(ContentType.JSON)
            .body(Map.of("title", title, "body", body)).put("/admin/notices/{id}", older.getId())
            .then().statusCode(200);
        AdminNoticeDetailResponse updated = response.extract().as(AdminNoticeDetailResponse.class);
        Notice persisted = noticeRepository.getByIdAndDeletedAtIsNullOrThrow(older.getId());
        JsonPath publicDetail = RestAssuredMockMvc.given().get("/notices/{id}", older.getId())
            .then().statusCode(200).extract().jsonPath();

        // then
        assertAll(
            () -> assertThat(response.extract().jsonPath().getMap("").keySet())
                .containsExactlyInAnyOrder("id", "title", "body", "createdAt", "notificationSentAt"),
            () -> assertThat(updated.id()).isEqualTo(older.getId()),
            () -> assertThat(updated.title()).isEqualTo(title),
            () -> assertThat(updated.body()).isEqualTo(body),
            () -> assertThat(updated.createdAt()).isEqualTo(before.getCreatedAt()),
            () -> assertThat(persisted.getTitle()).isEqualTo(title),
            () -> assertThat(persisted.getBody()).isEqualTo(body),
            () -> assertThat(persisted.getCreatedAt()).isEqualTo(before.getCreatedAt()),
            () -> assertThat(adminIds).containsExactly(newer.getId(), older.getId()),
            () -> assertThat(publicIds).containsExactly(newer.getId(), older.getId()),
            () -> assertThat(givenWithSession().get("/admin/notices").then().statusCode(200)
                .extract().jsonPath().getList("notices.id", Long.class)).containsExactlyElementsOf(adminIds),
            () -> assertThat(RestAssuredMockMvc.given().get("/notices").then().statusCode(200)
                .extract().jsonPath().getList("data.notices.id", Long.class)).containsExactlyElementsOf(publicIds),
            () -> assertThat(publicDetail.getString("data.title")).isEqualTo(title),
            () -> assertThat(publicDetail.getString("data.body")).isEqualTo(body),
            () -> assertThat(LocalDateTime.parse(publicDetail.getString("data.createdAt")))
                .isEqualTo(before.getCreatedAt())
        );
    }

    @DisplayName("공지 삭제는 관리자와 공개 목록 및 상세에서 제외한다")
    @Test
    void deleteNoticeExcludesPublicly() {
        // given
        Notice target = noticeRepository.save(new Notice("삭제할 공지", "본문"));
        Notice active = noticeRepository.save(new Notice("유지할 공지", "본문"));

        // when
        String body = givenWithSession().delete("/admin/notices/{id}", target.getId())
            .then().statusCode(204).extract().asString();
        JsonPath adminList = givenWithSession().get("/admin/notices").then().statusCode(200)
            .extract().jsonPath();
        JsonPath publicList = RestAssuredMockMvc.given().get("/notices").then().statusCode(200)
            .extract().jsonPath();

        // then
        assertAll(
            () -> assertThat(body).isEmpty(),
            () -> assertThat(adminList.getList("notices.id", Long.class)).containsExactly(active.getId()),
            () -> assertThat(adminList.getLong("totalCount")).isEqualTo(1L),
            () -> assertThat(publicList.getList("data.notices.id", Long.class)).containsExactly(active.getId()),
            () -> assertThat(publicList.getLong("data.totalCount")).isEqualTo(1L)
        );
        givenWithSession().get("/admin/notices/{id}", target.getId()).then().statusCode(404);
        RestAssuredMockMvc.given().get("/notices/{id}", target.getId()).then().statusCode(404);
        givenWithSession().delete("/admin/notices/{id}", target.getId()).then().statusCode(404);
    }

    @DisplayName("유효하지 않은 수정 요청은 400을 반환하고 기존 제목과 본문을 보존한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("invalidUpdateRequests")
    void rejectInvalidUpdateRequest(Map<String, Object> body) {
        // given
        Notice notice = noticeRepository.save(new Notice("원래 제목", "원래 본문"));

        // when
        givenWithSession().contentType(ContentType.JSON).body(body)
            .put("/admin/notices/{id}", notice.getId()).then().statusCode(400);

        // then
        Notice persisted = noticeRepository.getByIdAndDeletedAtIsNullOrThrow(notice.getId());
        assertThat(persisted.getTitle()).isEqualTo("원래 제목");
        assertThat(persisted.getBody()).isEqualTo("원래 본문");
    }

    static Stream<Arguments> invalidUpdateRequests() {
        return invalidRequests().filter(arguments -> {
            Map<?, ?> request = (Map<?, ?>) arguments.get()[0];
            return request.get("title") != null && request.get("body") != null;
        });
    }

    @DisplayName("수정 요청에서 null이거나 생략한 필드는 기존 값을 유지한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("partialUpdateRequests")
    void updateOnlyProvidedFields(String request, String expectedTitle, String expectedBody) {
        // given
        Notice notice = noticeRepository.save(new Notice("원래 제목", "원래 본문"));

        // when
        AdminNoticeDetailResponse response = givenWithSession().contentType(ContentType.JSON)
            .body(request).put("/admin/notices/{id}", notice.getId())
            .then().statusCode(200).extract().as(AdminNoticeDetailResponse.class);

        // then
        Notice persisted = noticeRepository.getByIdAndDeletedAtIsNullOrThrow(notice.getId());
        assertAll(
            () -> assertThat(response.title()).isEqualTo(expectedTitle),
            () -> assertThat(response.body()).isEqualTo(expectedBody),
            () -> assertThat(persisted.getTitle()).isEqualTo(expectedTitle),
            () -> assertThat(persisted.getBody()).isEqualTo(expectedBody)
        );
    }

    static Stream<Arguments> partialUpdateRequests() {
        return Stream.of(
            Arguments.of("{\"title\":\"새 제목\"}", "새 제목", "원래 본문"),
            Arguments.of("{\"body\":\"새 본문\"}", "원래 제목", "새 본문"),
            Arguments.of("{}", "원래 제목", "원래 본문"),
            Arguments.of("{\"title\":\"새 제목\",\"body\":null}", "새 제목", "원래 본문"),
            Arguments.of("{\"title\":null,\"body\":\"새 본문\"}", "원래 제목", "새 본문"),
            Arguments.of("{\"title\":null,\"body\":null}", "원래 제목", "원래 본문")
        );
    }

    @DisplayName("최대 표시 글자 수로 수정하면 원문을 저장한다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("maximumRequests")
    void acceptMaximumUpdateRequest(String title, String body) {
        // given
        Notice notice = noticeRepository.save(new Notice("기존 제목", "기존 본문"));

        // when
        AdminNoticeDetailResponse response = givenWithSession().contentType(ContentType.JSON)
            .body(Map.of("title", title, "body", body)).put("/admin/notices/{id}", notice.getId())
            .then().statusCode(200).extract().as(AdminNoticeDetailResponse.class);

        // then
        Notice persisted = noticeRepository.getByIdAndDeletedAtIsNullOrThrow(notice.getId());
        assertThat(response.title()).isEqualTo(title);
        assertThat(response.body()).isEqualTo(body);
        assertThat(persisted.getTitle()).isEqualTo(title);
        assertThat(persisted.getBody()).isEqualTo(body);
    }

    @DisplayName("없거나 삭제된 공지 수정과 재삭제는 404를 반환한다")
    @Test
    void rejectWritesForMissingOrDeletedNotice() {
        // given
        Notice deleted = noticeRepository.save(new Notice("삭제할 공지", "본문"));
        deleted.delete();
        noticeRepository.save(deleted);

        // when & then
        for (Long id : List.of(999999L, deleted.getId())) {
            givenWithSession().contentType(ContentType.JSON).body(Map.of("title", "새 제목", "body", "새 본문"))
                .put("/admin/notices/{id}", id).then().statusCode(404);
            givenWithSession().delete("/admin/notices/{id}", id).then().statusCode(404);
        }
    }

    @DisplayName("관리자가 공지 알림을 보내면 생성 건수와 발송 시각을 반환하고 목록과 상세에 발송 시각이 표시된다")
    @Test
    void sendNoticeNotificationAsAdmin() {
        // given
        hostRepository.save(HostFixture.createHost());
        hostRepository.save(HostFixture.createHost());
        AdminNoticeDetailResponse created = givenWithSession().contentType(ContentType.JSON)
            .body(new RegisterNoticeRequest("11월 정기 점검 안내", "본문")).post("/admin/notices")
            .then().statusCode(201).extract().as(AdminNoticeDetailResponse.class);

        // when
        AdminNoticeNotificationResponse response = givenWithNotificationRequest()
            .post("/admin/notices/{id}/notifications", created.id())
            .then().statusCode(200).extract().as(AdminNoticeNotificationResponse.class);

        // then
        AdminNoticeResponse list = givenWithSession().get("/admin/notices")
            .then().statusCode(200).extract().as(AdminNoticeResponse.class);
        AdminNoticeDetailResponse detail = givenWithSession().get("/admin/notices/{id}", created.id())
            .then().statusCode(200).extract().as(AdminNoticeDetailResponse.class);
        assertAll(
            () -> assertThat(created.notificationSentAt()).isNull(),
            () -> assertThat(response.noticeId()).isEqualTo(created.id()),
            () -> assertThat(response.createdCount()).isEqualTo(2),
            () -> assertThat(response.notificationSentAt()).isNotNull(),
            () -> assertThat(list.notices().getFirst().notificationSentAt()).isEqualTo(response.notificationSentAt()),
            () -> assertThat(detail.notificationSentAt()).isEqualTo(response.notificationSentAt())
        );
    }

    @DisplayName("이미 알림을 받은 호스트만 있는 공지 알림을 다시 보내면 생성 건수 0을 반환한다")
    @Test
    void resendNoticeNotificationReturnsZeroCreatedCount() {
        // given
        hostRepository.save(HostFixture.createHost());
        Notice notice = noticeRepository.save(new Notice("11월 정기 점검 안내", "본문"));
        givenWithNotificationRequest().post("/admin/notices/{id}/notifications", notice.getId())
            .then().statusCode(200);

        // when
        AdminNoticeNotificationResponse response = givenWithNotificationRequest()
            .post("/admin/notices/{id}/notifications", notice.getId())
            .then().statusCode(200).extract().as(AdminNoticeNotificationResponse.class);

        // then
        assertAll(
            () -> assertThat(response.createdCount()).isZero(),
            () -> assertThat(response.notificationSentAt()).isNotNull()
        );
    }

    @DisplayName("없거나 삭제된 공지의 알림을 보내면 404를 반환한다")
    @Test
    void rejectSendingNotificationOfMissingOrDeletedNotice() {
        // given
        Notice deleted = noticeRepository.save(new Notice("삭제할 공지", "본문"));
        deleted.delete();
        noticeRepository.save(deleted);

        // when & then
        for (Long id : List.of(999999L, deleted.getId())) {
            givenWithNotificationRequest().post("/admin/notices/{id}/notifications", id).then().statusCode(404);
        }
    }

    @DisplayName("공지 알림의 제목이나 본문이 비었거나 길이 제한을 넘으면 400을 반환하고 알림을 만들지 않는다")
    @ParameterizedTest(name = "[{index}]")
    @MethodSource("invalidNotificationContents")
    void rejectInvalidNotificationContent(String title, String body) {
        // given
        hostRepository.save(HostFixture.createHost());
        Notice notice = noticeRepository.save(new Notice("11월 정기 점검 안내", "본문"));

        // when & then
        givenWithSession().contentType(ContentType.JSON)
            .body(new SendNoticeNotificationRequest(title, body))
            .post("/admin/notices/{id}/notifications", notice.getId())
            .then().statusCode(400);
        assertThat(noticeRepository.getByIdAndDeletedAtIsNullOrThrow(notice.getId()).getNotificationSentAt()).isNull();
    }

    static Stream<Arguments> invalidNotificationContents() {
        return Stream.of(
            Arguments.of(null, "본문"),
            Arguments.of("제목", null),
            Arguments.of("   ", "본문"),
            Arguments.of("제목", "   "),
            Arguments.of("가".repeat(101), "본문"),
            Arguments.of("제목", "가".repeat(501)));
    }

    private MockMvcRequestSpecification givenWithNotificationRequest() {
        return givenWithSession().contentType(ContentType.JSON)
            .body(new SendNoticeNotificationRequest("점검 안내", "새벽 2시부터 4시까지 서비스를 이용할 수 없어요."));
    }

    private MockMvcRequestSpecification givenWithSession() {
        return RestAssuredMockMvc.given().postProcessors(withCookie(SESSION_COOKIE_NAME, sessionId));
    }
}
