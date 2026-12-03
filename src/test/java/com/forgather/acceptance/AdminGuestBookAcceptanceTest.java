package com.forgather.acceptance;

import static com.forgather.back_office.auth.session.SessionConstants.SESSION_COOKIE_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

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

import jakarta.servlet.http.Cookie;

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

    private Cookie sessionCookie;

    static ContentsStorage fakeStorage() {
        return new FakeContentStorage();
    }

    @BeforeEach
    void createAdminSession() {
        AdminUser admin = adminUserRepository.save(AdminUserFixture.createAdminUser("어드민"));
        String sessionId = sessionManager.createSession(admin.getId(), admin.getUsername()).getSessionId().getValue();
        sessionCookie = new Cookie(SESSION_COOKIE_NAME, sessionId);
    }

    @DisplayName("삭제되지 않은 공개 및 비공개 스페이스 방명록을 최신순으로 조회하고 스페이스별로 필터링한다")
    @Test
    void getGuestBooks() throws Exception {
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
        mockMvc.perform(adminGet("/admin/guestbooks?size=1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalCount").value(3))
            .andExpect(jsonPath("$.currentPage").value(1))
            .andExpect(jsonPath("$.guestBooks[0].id").value(higherId.getId().intValue()))
            .andExpect(jsonPath("$.guestBooks[0].spaceCode").value(privateSpace.getCode()))
            .andExpect(jsonPath("$.guestBooks[0].spaceName").value(privateSpace.getName()))
            .andExpect(jsonPath("$.guestBooks[0].nickname").value("작성자"))
            .andExpect(jsonPath("$.guestBooks[0].messagePreview").value("비공개 글"))
            .andExpect(jsonPath("$.guestBooks[0].photoCount").value(1));
        mockMvc.perform(adminGet("/admin/guestbooks?page=2&size=1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.guestBooks[0].id").value(lowerId.getId().intValue()));
        mockMvc.perform(adminGet("/admin/guestbooks?spaceCode=" + publicSpace.getCode()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalCount").value(2))
            .andExpect(jsonPath("$.guestBooks[0].id").value(lowerId.getId().intValue()))
            .andExpect(jsonPath("$.guestBooks[1].id").value(older.getId().intValue()));
        mockMvc.perform(adminGet("/admin/guestbooks?spaceCode=" + publicSpace.getCode().substring(0, 5)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalCount").value(0))
            .andExpect(jsonPath("$.guestBooks").isEmpty());
    }

    @DisplayName("상세는 전체 본문과 현재 사진을 제공하며 호스트 읽음 상태를 바꾸지 않는다")
    @Test
    void getGuestBookDetail() throws Exception {
        // given
        Space space = spaceRepository.save(SpaceFixture.createPrivateSpace());
        String message = "긴 본문입니다.\n".repeat(20);
        GuestBookCard card = saveCard(space, message);
        savePhotos(card);

        // when & then
        mockMvc.perform(adminGet("/admin/guestbooks/" + card.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.spaceCode").value(space.getCode()))
            .andExpect(jsonPath("$.message").value(message))
            .andExpect(jsonPath("$.photos.length()").value(1))
            .andExpect(jsonPath("$.photos[0].originalName").value("사진.webp"))
            .andExpect(jsonPath("$.photos[0].url").value("https://example.test/guestbook/active.webp"));
        assertThat(guestBookCardRepository.findByIdAndDeletedAtIsNull(card.getId()).orElseThrow().isRead()).isFalse();
    }

    @DisplayName("로그인한 관리자에게 방명록 화면과 메뉴를 제공한다")
    @Test
    void getGuestBookPage() throws Exception {
        // when & then
        mockMvc.perform(adminGet("/view/admin/guestbooks"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("스페이스 코드")))
            .andExpect(content().string(containsString("10자리 코드")));
        mockMvc.perform(get("/view/admin/guestbooks")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/admin/guestbooks")).andExpect(status().isUnauthorized());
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

    private RequestBuilder adminGet(String path) {
        return get(path).cookie(sessionCookie);
    }
}
