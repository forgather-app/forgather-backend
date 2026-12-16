document.addEventListener('DOMContentLoaded', function () {
    const element = id => document.getElementById(id);
    const form = element('notificationForm');
    const titleInput = element('notificationTitle');
    const bodyInput = element('notificationBody');
    const targetTypeSelect = element('notificationTargetType');
    const linkInput = element('notificationLink');
    const confirmModal = element('confirmModal');
    const sendButton = element('sendBtn');
    const tableBody = element('broadcastsTableBody');
    const textSegmenter = new Intl.Segmenter('ko', {granularity: 'grapheme'});
    const TITLE_LIMIT = 100;
    const BODY_LIMIT = 500;
    const LINK_LIMIT = 1000;
    // 서버 검증(SendNotificationRequest.LINK_PATTERN)과 같은 규칙이다.
    const LINK_PATTERN = /^https:\/\/\S+$/;
    const TARGET_TYPE_LABELS = {NOTICE: '공지', SPACE: '스페이스', GUEST_BOOK: '방명록', EXTERNAL: '외부 페이지'};
    let currentPage = 1;
    let listRequest = 0;
    let isSubmitting = false;
    let pendingRequest = null;
    let toastTimeout;

    function countCharacters(value) {
        return Array.from(textSegmenter.segment(value)).length;
    }

    function updateCharacterCount(input, countId, warningId, limit) {
        const count = countCharacters(input.value);
        const isOverLimit = count > limit;
        const counter = element(countId);
        counter.textContent = `${count.toLocaleString('ko-KR')}/${limit.toLocaleString('ko-KR')}`;
        counter.classList.toggle('notice-limit-exceeded', isOverLimit);
        element(warningId).hidden = !isOverLimit;
        input.setAttribute('aria-invalid', String(isOverLimit));
    }

    function updateCharacterCounts() {
        updateCharacterCount(titleInput, 'notificationTitleCount', 'notificationTitleWarning', TITLE_LIMIT);
        updateCharacterCount(bodyInput, 'notificationBodyCount', 'notificationBodyWarning', BODY_LIMIT);
    }

    // 링크는 비워 둘 수 있다. 입력했다면 형식과 길이를 확인하고, 문제가 있으면 안내 문구를 돌려준다.
    function linkProblem(link) {
        if (!link) return null;
        if (link.length > LINK_LIMIT) return `링크는 ${LINK_LIMIT.toLocaleString('ko-KR')}자 이하로 입력해주세요.`;
        if (!LINK_PATTERN.test(link)) return '링크는 https://로 시작하는 주소여야 하며, 공백을 넣을 수 없습니다.';
        return null;
    }

    function updateLinkWarning() {
        const problem = linkProblem(linkInput.value.trim());
        const warning = element('notificationLinkWarning');
        warning.textContent = problem || '';
        warning.hidden = !problem;
        linkInput.setAttribute('aria-invalid', String(Boolean(problem)));
        return problem;
    }

    function formatDate(value) {
        return value ? new Date(value).toLocaleString('ko-KR') : '-';
    }

    function targetTypeLabel(targetType) {
        if (!targetType) return '-';
        return TARGET_TYPE_LABELS[targetType] || targetType;
    }

    function showToast(message, type = 'success') {
        const toast = element('toast');
        clearTimeout(toastTimeout);
        toast.textContent = message;
        toast.className = `toast ${type} show`;
        toastTimeout = setTimeout(() => toast.classList.remove('show'), 3000);
    }

    function showFormError(message) {
        element('formError').textContent = message;
        element('formError').hidden = false;
    }

    function setSubmitting(isBusy) {
        isSubmitting = isBusy;
        sendButton.disabled = isBusy;
        sendButton.textContent = isBusy ? '발송 중...' : '발송';
        [titleInput, bodyInput, targetTypeSelect, linkInput, element('openConfirmBtn'), element('retryListBtn')]
            .forEach(control => {
                control.disabled = isBusy;
            });
    }

    function closeConfirm() {
        if (isSubmitting) return;
        confirmModal.close();
    }

    function createCell(text, className) {
        const cell = document.createElement('td');
        cell.className = `px-lg py-md align-top ${className || ''}`;
        cell.textContent = text;
        return cell;
    }

    function renderBroadcasts(broadcasts) {
        tableBody.replaceChildren();
        element('emptyMessage').hidden = broadcasts.length > 0;
        broadcasts.forEach(broadcast => {
            const row = document.createElement('tr');
            row.appendChild(createCell(formatDate(broadcast.createdAt), 'text-sm text-text-secondary'));

            const contentCell = createCell('', '');
            const title = document.createElement('p');
            title.className = 'notice-text font-medium';
            title.textContent = broadcast.title;
            const body = document.createElement('p');
            body.className = 'notice-text text-sm text-text-secondary';
            body.textContent = broadcast.body;
            contentCell.append(title, body);
            row.appendChild(contentCell);

            row.appendChild(createCell(targetTypeLabel(broadcast.targetType), 'text-sm'));
            row.appendChild(createCell(broadcast.link || '-', 'notice-text text-sm'));
            row.appendChild(createCell(`${broadcast.createdCount.toLocaleString('ko-KR')}건`, 'text-sm'));
            row.appendChild(createCell(broadcast.adminName, 'notice-text text-sm'));
            tableBody.appendChild(row);
        });
    }

    async function loadBroadcasts(page = 1) {
        const request = ++listRequest;
        element('listLoading').hidden = false;
        element('listError').hidden = true;
        try {
            const result = await API.getNotificationBroadcasts(page);
            if (request !== listRequest) return;
            currentPage = result.currentPage;
            renderBroadcasts(result.broadcasts);
            element('totalCountInfo').textContent = `전체 ${result.totalCount.toLocaleString('ko-KR')}건`;
            PaginationUtil.render(element('pagination'), result.currentPage, result.totalPages,
                result.totalCount, pageNumber => {
                    if (!isSubmitting) loadBroadcasts(pageNumber);
                });
        } catch (error) {
            if (request !== listRequest) return;
            element('listErrorMessage').textContent = error.message || '발송 이력을 불러오지 못했습니다.';
            element('listError').hidden = false;
        } finally {
            if (request === listRequest) element('listLoading').hidden = true;
        }
    }

    titleInput.addEventListener('input', updateCharacterCounts);
    bodyInput.addEventListener('input', updateCharacterCounts);
    linkInput.addEventListener('input', updateLinkWarning);

    // 전원에게 나가고 취소할 수 없으므로, 입력을 확인한 뒤 내용을 다시 보여주고 한 번 더 확인받는다.
    form.addEventListener('submit', event => {
        event.preventDefault();
        if (isSubmitting) return;
        element('formError').hidden = true;
        const title = titleInput.value;
        const body = bodyInput.value;
        const link = linkInput.value.trim();
        if (!title.trim() || !body.trim()) {
            showFormError('알림 제목과 본문을 입력해주세요.');
            return;
        }
        if (countCharacters(title) > TITLE_LIMIT || countCharacters(body) > BODY_LIMIT) {
            showFormError('알림 제목 또는 본문이 글자 수 제한을 넘었습니다.');
            return;
        }
        if (updateLinkWarning()) {
            showFormError('링크 형식을 확인해주세요.');
            linkInput.focus();
            return;
        }
        pendingRequest = {title, body, targetType: targetTypeSelect.value || null, link: link || null};
        element('confirmTitle').textContent = pendingRequest.title;
        element('confirmBody').textContent = pendingRequest.body;
        element('confirmTargetType').textContent = targetTypeLabel(pendingRequest.targetType);
        element('confirmLink').textContent = pendingRequest.link || '없음 (알림을 눌러도 이동하지 않습니다)';
        element('confirmError').hidden = true;
        confirmModal.showModal();
        document.body.classList.add('modal-open');
    });

    sendButton.addEventListener('click', async () => {
        if (isSubmitting || !pendingRequest) return;
        setSubmitting(true);
        element('confirmError').hidden = true;
        let sent = false;
        try {
            const result = await API.sendNotification(pendingRequest);
            sent = true;
            pendingRequest = null;
            confirmModal.close();
            form.reset();
            updateCharacterCounts();
            updateLinkWarning();
            showToast(result.createdCount > 0
                ? `호스트 ${result.createdCount.toLocaleString('ko-KR')}명에게 알림을 보냈습니다.`
                : '알림을 받을 호스트가 없습니다.');
        } catch (error) {
            element('confirmError').textContent = error.message || '알림 발송에 실패했습니다. 다시 시도해주세요.';
            element('confirmError').hidden = false;
        } finally {
            setSubmitting(false);
        }
        // 응답을 받지 못했어도 서버에서는 발송됐을 수 있으므로, 실패해도 이력을 다시 불러와 확인할 수 있게 한다.
        await loadBroadcasts(sent ? 1 : currentPage);
    });

    element('cancelConfirmBtn').addEventListener('click', closeConfirm);
    confirmModal.addEventListener('cancel', event => {
        if (isSubmitting) event.preventDefault();
    });
    confirmModal.addEventListener('close', () => {
        document.body.classList.remove('modal-open');
    });
    element('retryListBtn').addEventListener('click', () => loadBroadcasts(currentPage));
    element('logoutBtn').addEventListener('click', () => Auth.logout());

    updateCharacterCounts();
    loadBroadcasts(1);
});
