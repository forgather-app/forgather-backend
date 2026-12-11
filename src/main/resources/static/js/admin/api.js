/**
 * API Utility Module
 * Fetch API를 사용한 HTTP 요청 유틸리티
 * 세션 기반 인증 (Cookie 자동 전송)
 */

const API = {
    /**
     * API 기본 URL
     */
    BASE_URL: '/admin',

    /**
     * HTTP 메서드
     */
    METHOD: {
        GET: 'GET',
        POST: 'POST',
        PUT: 'PUT',
        DELETE: 'DELETE',
        PATCH: 'PATCH'
    },

    /**
     * 기본 헤더 생성
     * @returns {object} 헤더 객체
     */
    getHeaders() {
        return {
            'Content-Type': 'application/json'
        };
    },

    /**
     * Fetch 요청 래퍼
     *
     * @param {string} url - 요청 URL
     * @param {object} options - Fetch 옵션
     * @returns {Promise<object>} 응답 데이터
     *
     * 세션 인증:
     * - Cookie가 자동으로 전송됨 (credentials: 'same-origin')
     * - 401 에러 시 로그인 페이지로 리다이렉트
     *
     * @throws {Error} 네트워크 에러, 인증 실패, 권한 없음, 리소스 없음, 서버 에러 등
     */
    async request(url, options = {}) {
        try {
            // Cookie 자동 전송을 위해 credentials 설정
            options.credentials = 'same-origin';

            const response = await fetch(url, options);

            // 401 Unauthorized - 세션 만료 또는 미인증
            if (response.status === 401) {
                console.warn('[API] 401 Unauthorized:', url);
                Auth.logout();
                throw new Error('세션이 만료되었습니다. 다시 로그인해주세요.');
            }

            // 403 Forbidden - 권한 없음
            if (response.status === 403) {
                throw new Error('접근 권한이 없습니다.');
            }

            // 404 Not Found
            if (response.status === 404) {
                throw new Error('요청한 리소스를 찾을 수 없습니다.');
            }

            // 500 Internal Server Error
            if (response.status >= 500) {
                throw new Error('서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.');
            }

            // 에러 응답 처리
            if (!response.ok) {
                const errorData = await response.json().catch(() => null);
                const message = errorData?.message || `요청 실패 (${response.status})`;
                throw new Error(message);
            }

            // 204 No Content 또는 빈 응답
            if (response.status === 204 || response.headers.get('Content-Length') === '0') {
                return null;
            }

            return await response.json();
        } catch (error) {
            console.error('[API] Request Error:', error.message);
            throw error;
        }
    },

    /**
     * GET 요청
     * @param {string} endpoint - API 엔드포인트
     * @param {object} params - 쿼리 파라미터
     * @returns {Promise<object>} 응답 데이터
     */
    async get(endpoint, params = {}) {
        const url = new URL(this.BASE_URL + endpoint, window.location.origin);

        // 쿼리 파라미터 추가
        Object.keys(params).forEach(key => {
            if (params[key] !== null && params[key] !== undefined) {
                url.searchParams.append(key, params[key]);
            }
        });

        return this.request(url.toString(), {
            method: this.METHOD.GET,
            headers: this.getHeaders()
        });
    },

    /**
     * POST 요청
     * @param {string} endpoint - API 엔드포인트
     * @param {object} data - 요청 본문 데이터
     * @returns {Promise<object>} 응답 데이터
     */
    async post(endpoint, data = {}) {
        const url = this.BASE_URL + endpoint;

        return this.request(url, {
            method: this.METHOD.POST,
            headers: this.getHeaders(),
            body: JSON.stringify(data)
        });
    },

    /**
     * PUT 요청
     * @param {string} endpoint - API 엔드포인트
     * @param {object} data - 요청 본문 데이터
     * @returns {Promise<object>} 응답 데이터
     */
    async put(endpoint, data = {}) {
        const url = this.BASE_URL + endpoint;

        return this.request(url, {
            method: this.METHOD.PUT,
            headers: this.getHeaders(),
            body: JSON.stringify(data)
        });
    },

    /**
     * DELETE 요청
     * @param {string} endpoint - API 엔드포인트
     * @returns {Promise<object>} 응답 데이터
     */
    async delete(endpoint) {
        const url = this.BASE_URL + endpoint;

        return this.request(url, {
            method: this.METHOD.DELETE,
            headers: this.getHeaders()
        });
    },

    /**
     * 로그인 API
     * @param {string} username - 사용자명
     * @param {string} password - 비밀번호
     * @returns {Promise<object>} 로그인 응답 (sessionId) + Set-Cookie 헤더
     */
    async login(username, password) {
        return this.post('/login', {username, password});
    },

    /**
     * Space 목록 조회 API (전체 - 필터 없음)
     * @param {number} page - 페이지 번호 (1부터 시작)
     * @param {number} size - 페이지 크기
     * @param {string} sort - 정렬 파라미터 (예: 'createdAt,desc')
     * @returns {Promise<object>} Space 목록 응답
     */
    async getSpaces(page = 1, size = 15, sort = 'createdAt,desc') {
        return this.get('/spaces', {page, size, sort});
    },

    /**
     * Space 목록 조회 API (필터링)
     *
     * @param {number} page - 페이지 번호 (1부터 시작)
     * @param {number} size - 페이지 크기
     * @param {object} filters - 필터 조건 객체
     * @param {boolean|null} filters.hasProduct - 작품 소개 등록 여부 (true: 등록함, false: 미등록, null: 전체)
     * @param {string} sort - 정렬 파라미터 (예: 'createdAt,desc')
     * @returns {Promise<object>} Space 목록 응답
     *
     * 엔드포인트: GET /admin/spaces/search
     *
     * 쿼리 파라미터:
     * - page: 페이지 번호 (필수)
     * - size: 페이지 크기 (필수)
     * - sort: 정렬 (예: 'createdAt,desc')
     * - hasProduct: 작품 소개 등록 여부 (선택)
     *
     * 응답 구조:
     * - spaces: Space 목록 배열
     * - currentPage: 현재 페이지 번호 (1부터 시작)
     * - pageSize: 페이지 크기
     * - totalCount: 전체 Space 개수
     * - totalPages: 전체 페이지 수
     *
     * 사용 예시:
     * ```javascript
     * // 작품 소개 등록한 스페이스만 조회
     * const response = await API.getSpacesByFilters(1, 15, { hasProduct: true });
     *
     * // 작품 소개 미등록 스페이스만 조회
     * const response = await API.getSpacesByFilters(1, 15, { hasProduct: false });
     * ```
     *
     * 주의:
     * - filters.hasProduct가 null이면 해당 파라미터는 쿼리에 포함되지 않음
     * - 필터 조건이 없으면 getSpaces() 함수를 사용하는 것이 더 적합
     * - 향후 다른 필터 추가 시 filters 객체에 프로퍼티 추가
     */
    async getSpacesByFilters(page = 1, size = 15, filters = {}, sort = 'createdAt,desc') {
        const params = {page, size, sort};

        // hasProduct 필터가 명시적으로 true 또는 false인 경우에만 파라미터에 추가
        if (filters.hasProduct !== null && filters.hasProduct !== undefined) {
            params.hasProduct = filters.hasProduct;
        }

        return this.get('/spaces/search', params);
    },

    /**
     * Space 상세 정보 조회 API
     *
     * @param {string} spaceCode - 조회할 스페이스 코드 (예: "e3f6b97f19")
     * @returns {Promise<object>} 스페이스 상세 정보 응답 (SpaceDetailResponse)
     * @returns {object} response.space - 스페이스 기본 정보 (id, code, name, isPublic)
     * @returns {number} response.productCount - 등록한 작품 소개 개수 (0 이상의 정수)
     * @returns {number} response.guestBookCount - 방명록 개수
     * @throws {Error} API 호출 실패 시 에러 (404: 존재하지 않는 스페이스, 401: 인증 실패 등)
     *
     * 사용 예시:
     * ```javascript
     * try {
     *     const detail = await API.getSpaceDetail('e3f6b97f19');
     *     console.log(detail.space.name); // "졸업 전시"
     *     console.log(detail.productCount); // 5 (등록한 작품 소개 개수)
     *     console.log(detail.guestBookCount); // 42
     * } catch (error) {
     *     console.error('Failed to load space detail:', error);
     * }
     * ```
     *
     * 주의:
     * - 이 함수는 비동기(async)이므로 반드시 await 또는 .then() 사용 필요
     * - 세션 쿠키가 자동으로 전송되므로 로그인 상태여야 함
     * - spaceCode는 URL 경로에 포함되므로 특수문자가 있는 경우 인코딩 필요 없음
     */
    async getSpaceDetail(spaceCode) {
        return this.get(`/spaces/${spaceCode}`, {});
    },

    /**
     * Space 이름 검색 API
     *
     * @param {string} name - 검색할 스페이스 이름 (부분 일치)
     * @param {number} page - 페이지 번호 (1부터 시작)
     * @param {number} size - 페이지 크기 (기본값: 15)
     * @param {string} sort - 정렬 파라미터 (예: 'createdAt,desc')
     * @returns {Promise<object>} Space 목록 응답
     *
     * 엔드포인트: GET /admin/spaces/search/by-name
     *
     * 사용 예시:
     * ```javascript
     * const response = await API.searchSpacesByName('졸업', 1, 15);
     * console.log(response.spaces); // 이름에 '졸업'이 포함된 스페이스 목록
     * ```
     */
    async searchSpacesByName(name, page = 1, size = 15, sort = 'createdAt,desc') {
        return this.get('/spaces/search/by-name', { name, page, size, sort });
    },

    /**
     * Host 목록 조회 API
     *
     * @param {number} page - 페이지 번호 (1부터 시작)
     * @param {number} size - 페이지 크기 (기본값: 15)
     * @param {string} sort - 정렬 파라미터 (예: 'createdAt,desc')
     * @returns {Promise<object>} Host 목록 응답
     * @returns {Array} response.hosts - Host 목록 배열
     * @returns {number} response.currentPage - 현재 페이지 번호 (1부터 시작)
     * @returns {number} response.pageSize - 페이지 크기
     * @returns {number} response.totalCount - 전체 Host 개수
     * @returns {number} response.totalPages - 전체 페이지 수
     * @throws {Error} API 호출 실패 시 에러 (401: 인증 실패, 500: 서버 에러 등)
     *
     * Host 객체 구조:
     * - id: Host ID (숫자)
     * - name: Host 이름 (문자열)
     * - createdAt: 생성 일시 (ISO 8601 문자열)
     * - spaceCount: 소유한 Space 개수 (숫자)
     *
     * 사용 예시:
     * ```javascript
     * try {
     *     const response = await API.getHosts(1, 15);
     *     console.log(response.hosts); // [{ id: 1, name: "홍길동", ... }, ...]
     *     console.log(response.totalCount); // 100
     * } catch (error) {
     *     console.error('Failed to load hosts:', error);
     * }
     * ```
     *
     * 주의:
     * - 이 함수는 비동기(async)이므로 반드시 await 또는 .then() 사용 필요
     * - 세션 쿠키가 자동으로 전송되므로 로그인 상태여야 함
     * - 페이지 번호는 1부터 시작 (서버에서 0-based를 1-based로 변환하여 반환)
     */
    async getHosts(page = 1, size = 15, sort = 'createdAt,desc') {
        return this.get('/hosts', {page, size, sort});
    },

    /**
     * 신규 가입 추이 조회
     * @param {'DAY'|'WEEK'|'MONTH'} unit - 집계 단위
     * @param {string} [from] - 시작 월 (yyyy-MM, MONTH 전용)
     * @param {string} [to] - 종료 월 (yyyy-MM, MONTH 전용)
     * @returns {Promise<{unit: string, totalCount: number, points: {periodStart: string, count: number}[]}>}
     */
    async getSignupTrend(unit = 'DAY', from = null, to = null) {
        return this.get('/stats/signups', {unit, from, to});
    },

    /**
     * 특정 Host의 스페이스 목록 조회 API
     *
     * @param {number} hostId - 조회할 호스트 ID
     * @returns {Promise<object>} 호스트 스페이스 목록 응답 (HostSpacesResponse)
     * @returns {number} response.hostId - 호스트 ID
     * @returns {string} response.hostName - 호스트 이름
     * @returns {Array} response.spaces - 스페이스 목록 배열
     *
     * Space 객체 구조:
     * - id: Space ID (숫자)
     * - code: Space 코드 (문자열)
     * - name: Space 이름 (문자열)
     * - isPublic: 공개 여부 (boolean)
     * - createdAt: 생성 일시 (ISO 8601 문자열)
     * - updatedAt: 수정 일시 (ISO 8601 문자열)
     *
     * 엔드포인트: GET /admin/hosts/{hostId}/spaces
     */
    async getHostSpaces(hostId) {
        return this.get(`/hosts/${hostId}/spaces`, {});
    },

    /**
     * Host 이름 검색 API
     *
     * @param {string} name - 검색할 호스트 이름 (부분 일치)
     * @param {number} page - 페이지 번호 (1부터 시작)
     * @param {number} size - 페이지 크기 (기본값: 15)
     * @param {string} sort - 정렬 파라미터 (예: 'createdAt,desc')
     * @returns {Promise<object>} Host 목록 응답
     *
     * 엔드포인트: GET /admin/hosts/search/by-name
     *
     * 사용 예시:
     * ```javascript
     * const response = await API.searchHostsByName('홍길동', 1, 15);
     * console.log(response.hosts); // 이름에 '홍길동'이 포함된 호스트 목록
     * ```
     */
    async searchHostsByName(name, page = 1, size = 15, sort = 'createdAt,desc') {
        return this.get('/hosts/search/by-name', { name, page, size, sort });
    },

    /**
     * 작품 목록 조회 API
     *
     * @param {number} page - 페이지 번호 (1부터 시작)
     * @param {number} size - 페이지 크기 (기본값: 15)
     * @param {string} sort - 정렬 파라미터 (예: 'createdAt,desc')
     * @returns {Promise<object>} 작품 목록 응답 (AdminProductResponse)
     * @returns {Array} response.products - 작품 목록 배열
     * @returns {number} response.currentPage - 현재 페이지 번호 (1부터 시작)
     * @returns {number} response.pageSize - 페이지 크기
     * @returns {number} response.totalCount - 전체 작품 개수
     * @returns {number} response.totalPages - 전체 페이지 수
     *
     * 작품 객체 구조 (AdminProductSummaryResponse):
     * - id, title, authorName, spaceCode, spaceName, videoUrl, photoCount, createdAt, updatedAt
     *
     * 엔드포인트: GET /admin/products
     *
     * 주의:
     * - 정렬 값이 같은 작품은 서버가 id 정렬을 덧붙여 페이지 간 순서를 고정한다.
     */
    async getProducts(page = 1, size = 15, sort = 'createdAt,desc') {
        return this.get('/products', {page, size, sort});
    },

    /**
     * 작품 목록 조회 API (스페이스 코드 필터)
     *
     * @param {number} page - 페이지 번호 (1부터 시작)
     * @param {number} size - 페이지 크기
     * @param {object} filters - 필터 조건 객체
     * @param {string|null} filters.spaceCode - 스페이스 코드 (완전 일치, 비어 있으면 파라미터에서 제외)
     * @param {string} sort - 정렬 파라미터 (예: 'createdAt,desc')
     * @returns {Promise<object>} 작품 목록 응답 (AdminProductResponse)
     *
     * 엔드포인트: GET /admin/products/search
     */
    async getProductsByFilters(page = 1, size = 15, filters = {}, sort = 'createdAt,desc') {
        const params = {page, size, sort};

        if (filters.spaceCode !== null && filters.spaceCode !== undefined && filters.spaceCode !== '') {
            params.spaceCode = filters.spaceCode;
        }

        return this.get('/products/search', params);
    },

    /**
     * 작품명 검색 API
     *
     * @param {string} title - 검색할 작품명 (부분 일치)
     * @param {number} page - 페이지 번호 (1부터 시작)
     * @param {number} size - 페이지 크기 (기본값: 15)
     * @param {string} sort - 정렬 파라미터 (예: 'createdAt,desc')
     * @returns {Promise<object>} 작품 목록 응답 (AdminProductResponse)
     *
     * 엔드포인트: GET /admin/products/search/by-title
     */
    async searchProductsByTitle(title, page = 1, size = 15, sort = 'createdAt,desc') {
        return this.get('/products/search/by-title', {title, page, size, sort});
    },

    /**
     * 작품 상세 조회 API
     *
     * @param {number} productId - 조회할 작품 ID
     * @returns {Promise<object>} 작품 상세 응답 (AdminProductDetailResponse)
     * @returns {object} response.space - 소속 스페이스 요약 (id, code, name, isPublic, createdAt, updatedAt)
     * @returns {object|null} response.host - 스페이스 호스트 (id, name, nickname). 탈퇴했거나 미연결이면 null
     * @returns {Array} response.photos - 삭제되지 않은 사진 목록 (sortOrder 오름차순)
     *
     * 사진 객체 구조 (AdminProductPhotoResponse):
     * - id, sortOrder, originalName, capacity(bytes), createdAt (S3 경로는 내려주지 않음)
     *
     * 엔드포인트: GET /admin/products/{productId}
     */
    async getProductDetail(productId) {
        return this.get(`/products/${encodeURIComponent(productId)}`);
    },

    async getNotices(page = 1) {
        return this.get('/notices', {page});
    },

    async getNoticeDetail(noticeId) {
        return this.get(`/notices/${encodeURIComponent(noticeId)}`);
    },

    async updateNotice(noticeId, changes) {
        return this.put(`/notices/${encodeURIComponent(noticeId)}`, changes);
    },

    async deleteNotice(noticeId) {
        return this.delete(`/notices/${encodeURIComponent(noticeId)}`);
    },

    async createNotice(title, body, isImportant) {
        return this.post('/notices', {title, body, isImportant});
    },

    /**
     * 탈퇴하지 않은 호스트 전원에게 알림을 보낸다.
     *
     * @param {object} notification {title, body, targetType, link}. targetType과 link는 null일 수 있다
     * @returns {Promise<object>} {id, title, body, targetType, link, createdCount, adminName, createdAt}
     *
     * 엔드포인트: POST /admin/notifications
     */
    async sendNotification(notification) {
        return this.post('/notifications', notification);
    },

    /**
     * 알림 발송 이력을 최근에 보낸 순서로 조회한다.
     *
     * @returns {Promise<object>} {broadcasts, currentPage, pageSize, totalCount, totalPages}
     *
     * 엔드포인트: GET /admin/notifications
     */
    async getNotificationBroadcasts(page = 1) {
        return this.get('/notifications', {page});
    },

    /**
     * 보안 모니터링 요약 데이터 조회 API
     *
     * @returns {Promise<object>} 보안 요약 응답 (SecuritySummaryResponse)
     * @returns {number} response.todayBlocked - 오늘 차단된 요청 수
     * @returns {number} response.blockedRatio - 차단율 (%)
     * @returns {number} response.rateLimited - 429 Rate Limited 횟수
     * @returns {number} response.newAttackIps - 신규 공격 IP 수
     * @returns {number} response.unblocked4xx - 차단되지 않은 4xx 응답 수
     * @returns {object} response.attackTypes - 공격 유형별 건수 (key: 영문, value: 건수)
     * @returns {Array} response.topAttackIps - 상위 공격 IP 목록 [{ip, count}]
     * @returns {string} response.grafanaDashboardUrl - Grafana URL (빈 문자열일 수 있음)
     * @returns {boolean} response.prometheusAvailable - Prometheus 연결 상태
     *
     * 엔드포인트: GET /admin/security/summary
     */
    async getSecuritySummary() {
        return this.get('/security/summary');
    }
};

// 전역 객체로 노출
window.API = API;
