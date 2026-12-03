document.addEventListener('DOMContentLoaded', () => {
    const element = id => document.getElementById(id);
    const spaceCodeInput = element('spaceCodeInput');
    const rows = element('guestBookRows');
    const pagination = element('pagination');
    const modal = element('detailModal');
    const detailButtonTemplate = element('detailButtonTemplate');
    const pageUrl = new URL(window.location.href);
    let appliedSpaceCode = pageUrl.searchParams.get('spaceCode')?.trim() ?? '';
    let listRequest = 0;
    let detailRequest = 0;
    spaceCodeInput.value = appliedSpaceCode;

    function formatDate(value) {
        return value ? value.replace('T', ' ').slice(0, 19) : '-';
    }

    function detailButton(label, onClick) {
        const button = detailButtonTemplate.content.firstElementChild.cloneNode(true);
        button.firstElementChild.textContent = label;
        button.title = label;
        button.addEventListener('click', onClick);
        return button;
    }

    function renderRow(guestBook) {
        const row = document.createElement('tr');
        const space = detailButton(guestBook.spaceName, () => openSpaceDetail(guestBook.spaceCode));
        const preview = detailButton(guestBook.messagePreview?.trim() || '본문 없음',
            () => openGuestBookDetail(guestBook.id));
        const values = [formatDate(guestBook.createdAt), space, guestBook.nickname ?? '-', preview,
            guestBook.photoCount.toLocaleString('ko-KR')];
        for (const value of values) {
            const cell = row.insertCell();
            cell.className = 'px-md py-sm truncate text-text-primary';
            cell.append(value);
        }
        row.lastElementChild.classList.add('text-right');
        rows.append(row);
    }

    async function loadList(page = 1) {
        const request = ++listRequest;
        const status = element('listStatus');
        const listError = element('listError');
        status.textContent = '방명록을 불러오는 중입니다.';
        status.hidden = false;
        listError.hidden = true;
        rows.replaceChildren();
        pagination.style.display = 'none';
        try {
            const result = await API.get('/guestbooks', {page, spaceCode: appliedSpaceCode || null});
            if (request !== listRequest) return;

            result.guestBooks.forEach(renderRow);
            status.textContent = '조회된 방명록이 없습니다.';
            status.hidden = result.guestBooks.length > 0;
            PaginationUtil.render(pagination, result.currentPage, result.totalPages, result.totalCount, loadList);
        } catch (error) {
            if (request !== listRequest) return;

            status.hidden = true;
            listError.textContent = `방명록 목록을 불러오지 못했습니다. ${error.message}`;
            listError.hidden = false;
        }
    }

    function guestPageUrl(spaceCode, path) {
        const domain = window.location.hostname === 'api.forgather.app' ? 'forgather.app' : 'dev.forgather.app';
        return `https://${domain}/guest/${encodeURIComponent(spaceCode)}/${path}`;
    }

    function openSpaceDetail(spaceCode) {
        return openDetail('스페이스', 'spaceDetailContent', '스페이스로 이동',
            () => API.getSpaceDetail(encodeURIComponent(spaceCode)), detail => {
                const {space, productCount, guestBookCount} = detail;
                element('spaceDetailId').textContent = space.id;
                element('spaceDetailCode').textContent = space.code;
                element('spaceDetailName').textContent = space.name;
                element('spaceDetailVisibility').textContent = space.isPublic ? '공개' : '비공개';
                element('spaceDetailProductCount').textContent = productCount.toLocaleString('ko-KR');
                element('spaceDetailGuestBookCount').textContent = guestBookCount.toLocaleString('ko-KR');
                return guestPageUrl(space.code, 'home');
            });
    }

    function openGuestBookDetail(id) {
        return openDetail('방명록', 'detailContent', '방명록으로 이동',
            () => API.get(`/guestbooks/${id}`), detail => {
                element('detailCreatedAt').textContent = formatDate(detail.createdAt);
                element('detailSpace').textContent = detail.spaceName;
                element('detailNickname').textContent = detail.nickname ?? '-';
                element('detailMessage').textContent = detail.message || '본문 없음';
                element('detailNoPhotos').hidden = detail.photos.length > 0;
                const photos = detail.photos.map(photo => {
                    const item = document.createElement('li');
                    const image = document.createElement('img');
                    image.className = 'block max-w-full max-h-80 mx-auto rounded-lg object-contain';
                    image.alt = photo.originalName;
                    image.src = photo.url;
                    item.append(image);
                    return item;
                });
                element('detailPhotos').replaceChildren(...photos);
                return guestPageUrl(detail.spaceCode, `guestbook/${id}`);
            });
    }

    async function openDetail(label, contentId, linkLabel, load, render) {
        const request = ++detailRequest;
        const loading = element('detailLoading');
        const error = element('detailError');
        const actions = element('detailActions');
        const link = element('visitDetail');
        element('detailTitle').textContent = `${label} 상세`;
        loading.hidden = false;
        error.hidden = true;
        element('detailContent').hidden = true;
        element('spaceDetailContent').hidden = true;
        actions.hidden = true;
        link.removeAttribute('href');
        modal.showModal();

        try {
            const detail = await load();
            if (!modal.open || request !== detailRequest) return;

            link.href = render(detail);
            link.textContent = linkLabel;
            element(contentId).hidden = false;
            actions.hidden = false;
        } catch (cause) {
            if (!modal.open || request !== detailRequest) return;

            error.textContent = `${label} 상세를 불러오지 못했습니다. ${cause.message}`;
            error.hidden = false;
        } finally {
            if (request === detailRequest) loading.hidden = true;
        }
    }

    function applySpaceCode(spaceCode) {
        appliedSpaceCode = spaceCode.trim();
        spaceCodeInput.value = appliedSpaceCode;
        if (appliedSpaceCode) {
            pageUrl.searchParams.set('spaceCode', appliedSpaceCode);
        } else {
            pageUrl.searchParams.delete('spaceCode');
        }
        window.history.replaceState(window.history.state, '', pageUrl);
        loadList();
    }

    element('spaceSearchForm').addEventListener('submit', event => {
        event.preventDefault();
        applySpaceCode(spaceCodeInput.value);
    });
    element('resetSpaceSearch').addEventListener('click', () => applySpaceCode(''));
    element('closeDetail').addEventListener('click', () => modal.close());
    element('logoutBtn')?.addEventListener('click', () => Auth.logout());

    loadList();
});
