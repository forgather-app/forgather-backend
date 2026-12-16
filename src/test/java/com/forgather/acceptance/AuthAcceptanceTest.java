package com.forgather.acceptance;

import static com.forgather.fixture.TermFixture.createMarketingTerm;
import static com.forgather.fixture.TermFixture.createPrivacyTerm;
import static com.forgather.fixture.TermFixture.createServiceTerm;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertAll;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.forgather.domain.host.model.Host;
import com.forgather.domain.host.repository.HostRepository;
import com.forgather.domain.term.model.Term;
import com.forgather.domain.term.repository.jpa.TermJpaRepository;
import com.forgather.fixture.HostFixture;
import com.forgather.global.auth.util.AuthCookieProvider;
import com.forgather.global.auth.util.JwtTokenProvider;
import com.forgather.global.response.ResponseCode;

import io.restassured.http.ContentType;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.restassured.module.mockmvc.response.MockMvcResponse;
import io.restassured.response.ExtractableResponse;

@DisplayName("인수 테스트: Auth")
@AutoConfigureMockMvc
class AuthAcceptanceTest extends AcceptanceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HostRepository hostRepository;

    @Autowired
    private TermJpaRepository termJpaRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        RestAssuredMockMvc.mockMvc(mockMvc);
    }

    @DisplayName("닉네임이 없으면 내 정보의 온보딩 완료 여부가 false이다")
    @Test
    void getCurrentUserWhenNicknameIsMissing() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());

        // when
        ExtractableResponse<MockMvcResponse> response = RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .accept(ContentType.JSON)
            .when()
            .get("/auth/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract();

        // then
        assertAll(
            () -> assertThat(response.jsonPath().getString("code")).isEqualTo(ResponseCode.SUCCESS.name()),
            () -> assertThat(response.jsonPath().getBoolean("data.onboardingCompleted")).isFalse()
        );
    }

    @DisplayName("access token 쿠키로 내 정보를 조회한다")
    @Test
    void getCurrentUserWithAccessTokenCookie() {
        // given
        Host host = saveHost("쿠키호스트");
        String token = jwtTokenProvider.generateAccessToken(host.getId());

        // when
        ExtractableResponse<MockMvcResponse> response = RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .accept(ContentType.JSON)
            .when()
            .get("/auth/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract();

        // then
        assertThat(response.jsonPath().getLong("data.id")).isEqualTo(host.getId());
    }

    @DisplayName("access token 쿠키가 없으면 인증에 실패한다")
    @Test
    void failAuthenticationWithoutAccessTokenCookie() {
        // when & then
        RestAssuredMockMvc.given()
            .when()
            .get("/auth/me")
            .then()
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("code", equalTo(ResponseCode.UNAUTHORIZED.name()));
    }

    @DisplayName("access token 쿠키 값이 유효하지 않으면 인증에 실패한다")
    @Test
    void failAuthenticationWithInvalidAccessTokenCookie() {
        // when & then
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken("invalid-token"))
            .when()
            .get("/auth/me")
            .then()
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("code", equalTo(ResponseCode.JWT_INVALID.name()));
    }

    @DisplayName("refresh token 쿠키로 토큰을 재발급한다")
    @Test
    void refreshWithRefreshTokenCookie() {
        // given
        Host host = saveHost("쿠키호스트");
        String refreshToken = jwtTokenProvider.generateRefreshToken(host.getId());

        // when
        ExtractableResponse<MockMvcResponse> response = RestAssuredMockMvc.given()
            .postProcessors(withRefreshToken(refreshToken))
            .when()
            .post("/auth/refresh")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract();

        // then
        List<String> setCookieHeaders = response.headers().getValues(HttpHeaders.SET_COOKIE);
        assertAll(
            () -> assertThat(response.jsonPath().getString("data")).isNull(),
            () -> assertThat(setCookieHeaders).hasSize(2),
            () -> assertThat(response.cookie(AuthCookieProvider.ACCESS_TOKEN_COOKIE_NAME)).isNotBlank(),
            () -> assertThat(response.cookie(AuthCookieProvider.REFRESH_TOKEN_COOKIE_NAME)).isEqualTo(refreshToken)
        );
    }

    @DisplayName("refresh token 쿠키가 없으면 세션 갱신에 실패한다")
    @Test
    void failRefreshWithoutRefreshTokenCookie() {
        // when & then
        RestAssuredMockMvc.given()
            .when()
            .post("/auth/refresh")
            .then()
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("code", equalTo(ResponseCode.UNAUTHORIZED.name()));
    }

    @DisplayName("필수 약관 타입별 동의 이력이 있으면 내 정보의 온보딩 완료 여부가 true이다")
    @Test
    void getCurrentUserWhenRequiredTermTypesAreAgreed() {
        // given
        Host host = saveHost("포개더");
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term oldServiceTerm = termJpaRepository.save(createServiceTerm("0.9.0", "old service"));
        termJpaRepository.save(createServiceTerm("1.0.0", "latest service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        insertAgreeHistory(host.getId(), oldServiceTerm.getId());
        insertAgreeHistory(host.getId(), privacyTerm.getId());

        // when
        ExtractableResponse<MockMvcResponse> response = RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .accept(ContentType.JSON)
            .when()
            .get("/auth/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract();

        // then
        assertThat(response.jsonPath().getBoolean("data.onboardingCompleted")).isTrue();
    }

    @DisplayName("필수 약관 타입별 동의 이력이 없으면 내 정보의 온보딩 완료 여부가 false이다")
    @Test
    void getCurrentUserWhenRequiredTermTypeIsMissing() {
        // given
        Host host = saveHost("포개더");
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        insertAgreeHistory(host.getId(), serviceTerm.getId());

        // when
        ExtractableResponse<MockMvcResponse> response = RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .accept(ContentType.JSON)
            .when()
            .get("/auth/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract();

        // then
        assertThat(response.jsonPath().getBoolean("data.onboardingCompleted")).isFalse();
    }

    @DisplayName("기존 닉네임이 19자 또는 20자이고 필수 약관에 동의했으면 온보딩 완료 상태를 유지한다")
    @ValueSource(ints = {19, 20})
    @ParameterizedTest
    void getCurrentUserWhenLegacyNicknameExists(int nicknameLength) {
        // given
        Host host = saveHost(null);
        String nickname = "가".repeat(nicknameLength);
        jdbcTemplate.update("UPDATE host SET nickname = ? WHERE id = ?", nickname, host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        insertAgreeHistory(host.getId(), serviceTerm.getId());
        insertAgreeHistory(host.getId(), privacyTerm.getId());
        String token = jwtTokenProvider.generateAccessToken(host.getId());

        // when
        ExtractableResponse<MockMvcResponse> response = RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .accept(ContentType.JSON)
            .when()
            .get("/auth/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract();

        // then
        assertThat(response.jsonPath().getBoolean("data.onboardingCompleted")).isTrue();
    }

    @DisplayName("18자 복합 이모지 닉네임으로 온보딩을 제출하면 닉네임과 약관 동의 이력을 원자적으로 저장한다")
    @Test
    void submitOnboarding() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        Term marketingTerm = termJpaRepository.save(createMarketingTerm("1.0.0", "marketing"));

        String nickname = "🧑‍🧑‍🧒‍🧒".repeat(18);

        // when
        ExtractableResponse<MockMvcResponse> response = RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .accept(ContentType.JSON)
            .body(Map.of(
                "nickname", nickname,
                "agreedTermIds", List.of(serviceTerm.getId(), privacyTerm.getId(), marketingTerm.getId())
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract();

        // then
        Host savedHost = hostRepository.getByIdOrThrow(host.getId());

        assertAll(
            () -> assertThat(response.jsonPath().getString("code")).isEqualTo(ResponseCode.SUCCESS.name()),
            () -> assertThat(response.jsonPath().getString("data.name")).isEqualTo(nickname),
            () -> assertThat(response.jsonPath().getBoolean("data.onboardingCompleted")).isTrue(),
            () -> assertThat(savedHost.getName()).isEqualTo("카카오원본이름"),
            () -> assertThat(savedHost.getNickname()).isEqualTo(nickname),
            () -> assertThat(countAgreeHistories(host.getId())).isEqualTo(3)
        );
    }

    @DisplayName("존재하지 않는 약관 ID가 있으면 온보딩 제출에 실패하고 닉네임을 저장하지 않는다")
    @Test
    void rejectOnboardingWhenTermDoesNotExist() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .body(Map.of(
                "nickname", "포개더",
                "agreedTermIds", List.of(serviceTerm.getId(), 999_999L)
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value());

        // then
        Host savedHost = hostRepository.getByIdOrThrow(host.getId());

        assertAll(
            () -> assertThat(savedHost.getNickname()).isNull(),
            () -> assertThat(countAgreeHistories(host.getId())).isZero()
        );
    }

    @DisplayName("필수 약관 타입이 누락되면 온보딩 제출에 실패하고 닉네임을 저장하지 않는다")
    @Test
    void rejectOnboardingWhenRequiredTermTypeIsMissing() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .body(Map.of(
                "nickname", "포개더",
                "agreedTermIds", List.of(serviceTerm.getId())
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value());

        // then
        Host savedHost = hostRepository.getByIdOrThrow(host.getId());

        assertAll(
            () -> assertThat(savedHost.getNickname()).isNull(),
            () -> assertThat(countAgreeHistories(host.getId())).isZero()
        );
    }

    @DisplayName("닉네임이 19자이면 약관 검증 전에 온보딩 요청 검증에서 거절한다")
    @ValueSource(strings = {"가", "🧑‍🧑‍🧒‍🧒"})
    @ParameterizedTest
    void rejectOnboardingWhenNicknameExceedsMaxLength(String character) {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .body(Map.of("nickname", character.repeat(19), "agreedTermIds", List.of()))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("code", equalTo(ResponseCode.VALIDATION_FAILED.name()));

        // then
        assertThat(hostRepository.getByIdOrThrow(host.getId()).getNickname()).isNull();
        assertThat(countAgreeHistories(host.getId())).isZero();
    }

    @DisplayName("닉네임이 유효하지 않으면 온보딩 제출에 실패한다")
    @Test
    void rejectOnboardingWhenNicknameIsInvalid() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        List<Object> invalidNicknames = Arrays.asList(null, "   ", "123456789012345678901");

        // when
        for (Object invalidNickname : invalidNicknames) {
            Map<String, Object> request = new HashMap<>();
            request.put("nickname", invalidNickname);
            request.put("agreedTermIds", List.of(serviceTerm.getId(), privacyTerm.getId()));

            RestAssuredMockMvc.given()
                .postProcessors(withAccessToken(token))
                .contentType(ContentType.JSON)
                .body(request)
                .when()
                .post("/auth/onboarding")
                .then()
                .statusCode(HttpStatus.BAD_REQUEST.value());
        }

        // then
        Host savedHost = hostRepository.getByIdOrThrow(host.getId());

        assertAll(
            () -> assertThat(savedHost.getNickname()).isNull(),
            () -> assertThat(countAgreeHistories(host.getId())).isZero()
        );
    }

    @DisplayName("선택 약관을 거절하고 온보딩하면 거절 이력을 저장한다")
    @Test
    void submitOnboardingWithRejectedTerm() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        Term marketingTerm = termJpaRepository.save(createMarketingTerm("1.0.0", "marketing"));

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .accept(ContentType.JSON)
            .body(Map.of(
                "nickname", "포개더",
                "agreedTermIds", List.of(serviceTerm.getId(), privacyTerm.getId()),
                "rejectedTermIds", List.of(marketingTerm.getId())
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.OK.value());

        // then
        assertAll(
            () -> assertThat(countAgreeHistories(host.getId())).isEqualTo(2),
            () -> assertThat(countHistories(host.getId(), "REJECT")).isEqualTo(1)
        );
    }

    @DisplayName("이미 온보딩이 완료된 사용자가 거절로 재온보딩하면 실패하고 기존 동의를 유지한다")
    @Test
    void rejectReonboardingWhenOnboardingIsAlreadyCompleted() {
        // given
        Host host = saveHost("포개더");
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        Term marketingTerm = termJpaRepository.save(createMarketingTerm("1.0.0", "marketing"));
        insertAgreeHistory(host.getId(), serviceTerm.getId());
        insertAgreeHistory(host.getId(), privacyTerm.getId());
        insertAgreeHistory(host.getId(), marketingTerm.getId());

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .accept(ContentType.JSON)
            .body(Map.of(
                "nickname", "포개더",
                "agreedTermIds", List.of(serviceTerm.getId(), privacyTerm.getId()),
                "rejectedTermIds", List.of(marketingTerm.getId())
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.CONFLICT.value())
            .body("code", equalTo(ResponseCode.CONFLICT.name()));

        ExtractableResponse<MockMvcResponse> myTermsResponse = RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .accept(ContentType.JSON)
            .when()
            .get("/terms/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract();

        // then
        assertAll(
            () -> assertThat(countHistories(host.getId(), "REJECT")).isZero(),
            () -> assertThat(countAgreeHistories(host.getId())).isEqualTo(3),
            () -> assertThat(myTermsResponse.jsonPath()
                .getBoolean("data.find { it.type == 'MARKETING' }.isAgreed")).isTrue()
        );
    }

    @DisplayName("선택 약관에 대한 결정이 없으면 온보딩 제출에 실패한다")
    @Test
    void rejectOnboardingWhenOptionalTermDecisionIsMissing() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        termJpaRepository.save(createMarketingTerm("1.0.0", "marketing"));

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .body(Map.of(
                "nickname", "포개더",
                "agreedTermIds", List.of(serviceTerm.getId(), privacyTerm.getId())
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value());

        // then
        assertAll(
            () -> assertThat(hostRepository.getByIdOrThrow(host.getId()).getNickname()).isNull(),
            () -> assertThat(countAgreeHistories(host.getId())).isZero()
        );
    }

    @DisplayName("최신 버전이 아닌 구버전 약관 ID로 온보딩 제출하면 실패한다")
    @Test
    void rejectOnboardingWhenOutdatedTermIdSubmitted() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term oldServiceTerm = termJpaRepository.save(createServiceTerm("0.9.0", "old service"));
        termJpaRepository.save(createServiceTerm("1.0.0", "latest service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        Term marketingTerm = termJpaRepository.save(createMarketingTerm("1.0.0", "marketing"));

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .body(Map.of(
                "nickname", "포개더",
                "agreedTermIds", List.of(oldServiceTerm.getId(), privacyTerm.getId()),
                "rejectedTermIds", List.of(marketingTerm.getId())
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value());

        // then
        assertAll(
            () -> assertThat(hostRepository.getByIdOrThrow(host.getId()).getNickname()).isNull(),
            () -> assertThat(countAgreeHistories(host.getId())).isZero()
        );
    }

    @DisplayName("필수 약관을 거절하면 온보딩 제출에 실패한다")
    @Test
    void rejectOnboardingWhenRequiredTermIsRejected() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        Term marketingTerm = termJpaRepository.save(createMarketingTerm("1.0.0", "marketing"));

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .body(Map.of(
                "nickname", "포개더",
                "agreedTermIds", List.of(serviceTerm.getId(), marketingTerm.getId()),
                "rejectedTermIds", List.of(privacyTerm.getId())
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value());

        // then
        assertThat(countAgreeHistories(host.getId())).isZero();
    }

    @DisplayName("삭제된 약관을 거절 목록에 보내면 온보딩 제출에 실패한다")
    @Test
    void rejectOnboardingWhenRejectedTermIsDeleted() {
        // given
        Host host = saveHost(null);
        String token = jwtTokenProvider.generateAccessToken(host.getId());
        Term serviceTerm = termJpaRepository.save(createServiceTerm("1.0.0", "service"));
        Term privacyTerm = termJpaRepository.save(createPrivacyTerm("1.0.0", "privacy"));
        Term marketingTerm = termJpaRepository.save(createMarketingTerm("1.0.0", "marketing"));
        marketingTerm.delete();
        termJpaRepository.save(marketingTerm);

        // when
        RestAssuredMockMvc.given()
            .postProcessors(withAccessToken(token))
            .contentType(ContentType.JSON)
            .body(Map.of(
                "nickname", "포개더",
                "agreedTermIds", List.of(serviceTerm.getId(), privacyTerm.getId()),
                "rejectedTermIds", List.of(marketingTerm.getId())
            ))
            .when()
            .post("/auth/onboarding")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value());

        // then
        assertThat(countAgreeHistories(host.getId())).isZero();
    }

    private Host saveHost(String nickname) {
        Host host = new Host(HostFixture.randomCode(), "카카오원본이름", "posty@forgather.app");
        if (nickname != null) {
            host.updateNickname(nickname);
        }
        return hostRepository.save(host);
    }

    private void insertAgreeHistory(Long hostId, Long termId) {
        jdbcTemplate.update(
            "INSERT INTO host_term_history (host_id, term_id, action, created_at, updated_at) VALUES (?, ?, 'AGREE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            hostId,
            termId
        );
    }

    private int countAgreeHistories(Long hostId) {
        return countHistories(hostId, "AGREE");
    }

    private int countHistories(Long hostId, String action) {
        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM host_term_history WHERE host_id = ? AND action = ? AND deleted_at IS NULL",
            Integer.class,
            hostId,
            action
        );
        return count == null ? 0 : count;
    }
}
