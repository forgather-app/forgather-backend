package com.forgather.acceptance;

import static com.forgather.back_office.auth.session.SessionConstants.SESSION_COOKIE_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;

import com.forgather.back_office.auth.session.SessionManager;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.repository.AdminUserRepository;
import com.forgather.domain.guestbook.model.GuestBookCard;
import com.forgather.domain.guestbook.model.GuestBookCardPhoto;
import com.forgather.domain.guestbook.repository.GuestBookCardPhotoRepository;
import com.forgather.domain.guestbook.repository.GuestBookCardRepository;
import com.forgather.domain.space.model.Space;
import com.forgather.domain.space.repository.SpaceRepository;
import com.forgather.domain.upload.domain.ContentsStorage;
import com.forgather.fake.FakeContentStorage;
import com.forgather.fixture.AdminUserFixture;
import com.forgather.fixture.SpaceFixture;

import io.restassured.module.mockmvc.RestAssuredMockMvc;
import io.restassured.module.mockmvc.specification.MockMvcRequestSpecification;

@AutoConfigureMockMvc
class AdminGuestBookAcceptanceTest extends AcceptanceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminUserRepository adminUserRepository;

    @Autowired
    private SessionManager sessionManager;

    @Autowired
    private SpaceRepository spaceRepository;

    @Autowired
    private GuestBookCardRepository guestBookCardRepository;

    @Autowired
    private GuestBookCardPhotoRepository photoRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @TestBean(methodName = "fakeStorage")
    private ContentsStorage contentsStorage;

    private String sessionId;

    static ContentsStorage fakeStorage() {
        return new FakeContentStorage();
    }

    @BeforeEach
    void createAdminSession() {
        AdminUser admin = adminUserRepository.save(AdminUserFixture.createAdminUser("어드민"));
        sessionId = sessionManager.createSession(admin.getId(), admin.getUsername()).getSessionId().getValue();
        RestAssuredMockMvc.mockMvc(mockMvc);
    }

    @DisplayName("삭제되지 않은 공개 및 비공개 스페이스 방명록을 최신순으로 조회하고 스페이스별로 필터링한다")
    @Test
    void getGuestBooks() {
        // given
        Space publicSpace = spaceRepository.save(SpaceFixture.createSpace());
        Space privateSpace = spaceRepository.save(SpaceFixture.createPrivateSpace());
        GuestBookCard older = saveCard(publicSpace, "이전 글");
        GuestBookCard lowerId = saveCard(publicSpace, "공개 글");
        GuestBookCard higherId = saveCard(privateSpace, "비공개 글");
        GuestBookCard deleted = new GuestBookCard(privateSpace, "작성자", "삭제된 글");
        deleted.delete();
        guestBookCardRepository.save(deleted);
        setCreatedAt(older, "2026-12-01 10:00:00");
        setCreatedAt(lowerId, "2026-12-02 10:00:00");
        setCreatedAt(higherId, "2026-12-02 10:00:00");
        savePhotos(higherId);

        // when & then
        givenWithSession()
            .queryParam("size", 1)
            .when()
            .get("/admin/guestbooks")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("totalCount", equalTo(3))
            .body("currentPage", equalTo(1))
            .body("guestBooks[0].id", equalTo(higherId.getId().intValue()))
            .body("guestBooks[0].spaceCode", equalTo(privateSpace.getCode()))
            .body("guestBooks[0].spaceName", equalTo(privateSpace.getName()))
            .body("guestBooks[0].nickname", equalTo("작성자"))
            .body("guestBooks[0].messagePreview", equalTo("비공개 글"))
            .body("guestBooks[0].photoCount", equalTo(1));
        givenWithSession()
            .queryParam("page", 2)
            .queryParam("size", 1)
            .when()
            .get("/admin/guestbooks")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("guestBooks[0].id", equalTo(lowerId.getId().intValue()));
        givenWithSession()
            .queryParam("spaceCode", publicSpace.getCode())
            .when()
            .get("/admin/guestbooks")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("totalCount", equalTo(2))
            .body("guestBooks[0].id", equalTo(lowerId.getId().intValue()))
            .body("guestBooks[1].id", equalTo(older.getId().intValue()));
        givenWithSession()
            .queryParam("spaceCode", publicSpace.getCode().substring(0, 5))
            .when()
            .get("/admin/guestbooks")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("totalCount", equalTo(0))
            .body("guestBooks", empty());
    }

    @DisplayName("상세는 전체 본문과 현재 사진을 제공하며 호스트 읽음 상태를 바꾸지 않는다")
    @Test
    void getGuestBookDetail() {
        // given
        Space space = spaceRepository.save(SpaceFixture.createPrivateSpace());
        String message = "긴 본문입니다.\n".repeat(20);
        GuestBookCard card = saveCard(space, message);
        savePhotos(card);

        // when & then
        givenWithSession()
            .when()
            .get("/admin/guestbooks/{guestBookId}", card.getId())
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("spaceCode", equalTo(space.getCode()))
            .body("message", equalTo(message))
            .body("photos", hasSize(1))
            .body("photos[0].originalName", equalTo("사진.webp"))
            .body("photos[0].url", equalTo("https://example.test/guestbook/active.webp"));
        assertThat(guestBookCardRepository.findByIdAndDeletedAtIsNull(card.getId()).orElseThrow().isRead()).isFalse();
    }

    @DisplayName("로그인한 관리자에게 방명록 화면과 메뉴를 제공한다")
    @Test
    void getGuestBookPage() {
        // when & then
        givenWithSession()
            .when()
            .get("/view/admin/guestbooks")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body(containsString("스페이스 코드"))
            .body(containsString("10자리 코드"));
        RestAssuredMockMvc.given()
            .when()
            .get("/view/admin/guestbooks")
            .then()
            .statusCode(HttpStatus.FOUND.value());
        RestAssuredMockMvc.given()
            .when()
            .get("/admin/guestbooks")
            .then()
            .statusCode(HttpStatus.UNAUTHORIZED.value());
    }

    private GuestBookCard saveCard(Space space, String message) {
        return guestBookCardRepository.save(new GuestBookCard(space, "작성자", message));
    }

    private void savePhotos(GuestBookCard card) {
        GuestBookCardPhoto active = new GuestBookCardPhoto("사진.webp", "guestbook/active.webp", 1024L, card);
        GuestBookCardPhoto deleted = new GuestBookCardPhoto("삭제.webp", "guestbook/deleted.webp", 1024L, card);
        deleted.delete();
        photoRepository.saveAll(List.of(active, deleted));
    }

    private void setCreatedAt(GuestBookCard card, String createdAt) {
        jdbcTemplate.update("UPDATE guest_book_card SET created_at = ? WHERE id = ?", createdAt, card.getId());
    }

    private MockMvcRequestSpecification givenWithSession() {
        return RestAssuredMockMvc.given().postProcessors(withCookie(SESSION_COOKIE_NAME, sessionId));
    }
}
