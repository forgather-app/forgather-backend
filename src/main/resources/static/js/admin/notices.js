document.addEventListener('DOMContentLoaded', function () {
    const element = id => document.getElementById(id);
    const tableBody = element('noticesTableBody');
    const createModal = element('createModal');
    const detailModal = element('detailModal');
    const sendModal = element('sendModal');
    const notificationForm = element('notificationForm');
    const notificationTitleInput = element('notificationTitle');
    const notificationBodyInput = element('notificationBody');
    const submitNotificationButton = element('submitNotificationBtn');
    const form = element('noticeForm');
    const submitButton = element('submitNoticeBtn');
    const titleInput = element('noticeTitle');
    const bodyInput = element('noticeBody');
    const textSegmenter = new Intl.Segmenter('ko', {granularity: 'grapheme'});
    let currentPage = 1;
    let listRequest = 0;
    let detailRequest = 0;
    let currentNoticeId = null;
    let isSubmitting = false;
    let formMode = 'create';
    let editingNoticeId = null;
    let initialFormValues = null;
    let loadedNotice = null;
    let toastTimeout;

    function updateCharacterCount(input, countId, warningId, limit) {
        const count = Array.from(textSegmenter.segment(input.value)).length;
        const isOverLimit = count > limit;
        const counter = element(countId);
        counter.textContent = `${count.toLocaleString('ko-KR')}/${limit.toLocaleString('ko-KR')}`;
        counter.classList.toggle('notice-limit-exceeded', isOverLimit);
        element(warningId).hidden = !isOverLimit;
        input.setAttribute('aria-invalid', String(isOverLimit));
    }

    function updateCharacterCounts() {
        updateCharacterCount(titleInput, 'titleCount', 'titleWarning', 100);
        updateCharacterCount(bodyInput, 'bodyCount', 'bodyWarning', 10000);
    }

    function updateNotificationCharacterCounts() {
        updateCharacterCount(notificationTitleInput, 'notificationTitleCount', 'notificationTitleWarning', 100);
        updateCharacterCount(notificationBodyInput, 'notificationBodyCount', 'notificationBodyWarning', 500);
    }

    notificationTitleInput.addEventListener('input', updateNotificationCharacterCounts);
    notificationBodyInput.addEventListener('input', updateNotificationCharacterCounts);
    titleInput.addEventListener('input', updateCharacterCounts);
    bodyInput.addEventListener('input', updateCharacterCounts);

    function formatDate(value) {
        return value ? new Date(value).toLocaleString('ko-KR') : '-';
    }

    function formatNotificationSentAt(value) {
        return value ? formatDate(value) : '미발송';
    }

    // 전원에게 보내는 알림은 취소할 수 없으므로, 처음 보내는지 다시 보내는지에 따라 대상을 구분해 안내한다.
    function notificationGuide(notice) {
        if (!notice.notificationSentAt) {
            return '탈퇴하지 않은 호스트 전원에게 아래 제목과 본문으로 알림을 보냅니다.\n보낸 알림은 취소할 수 없습니다.';
        }
        return `이 공지의 알림을 ${formatDate(notice.notificationSentAt)}에 보냈습니다.\n` +
            '다시 보내면 아직 알림을 받지 않은 호스트에게만 아래 제목과 본문으로 보냅니다.';
    }

    function showToast(message, type = 'success') {
        const toast = element('toast');
        clearTimeout(toastTimeout);
        toast.textContent = message;
        toast.className = `toast ${type} show`;
        toastTimeout = setTimeout(() => toast.classList.remove('show'), 3000);
    }

    function openModal(modal) {
        modal.showModal();
        document.body.classList.add('modal-open');
    }

    function closeModal(modal) {
        if (isSubmitting) return;
        modal.close();
    }

    [createModal, detailModal, sendModal].forEach(modal => {
        modal.addEventListener('close', () => {
            if (modal === detailModal) {
                detailRequest++;
                currentNoticeId = null;
                loadedNotice = null;
                updateActions();
            }
            if (!createModal.open && !detailModal.open && !sendModal.open) {
                document.body.classList.remove('modal-open');
            }
        });
        modal.addEventListener('click', event => {
            if (event.target !== modal) return;
            const bounds = modal.getBoundingClientRect();
            if (event.clientX < bounds.left || event.clientX > bounds.right ||
                event.clientY < bounds.top || event.clientY > bounds.bottom) closeModal(modal);
        });
        modal.addEventListener('cancel', event => {
            if (isSubmitting) event.preventDefault();
        });
    });
    document.querySelectorAll('[data-close]').forEach(button => {
        button.addEventListener('click', () => closeModal(element(button.dataset.close)));
    });

    function renderNotices(notices) {
        tableBody.replaceChildren();
        notices.forEach(notice => {
            const row = document.createElement('tr');
            const titleCell = document.createElement('td');
            titleCell.className = 'px-lg py-md';
            const button = document.createElement('button');
            button.type = 'button';
            button.className = 'notice-title-button notice-text';
            button.dataset.noticeId = notice.id;
            button.textContent = notice.title;
            titleCell.appendChild(button);
            const dateCell = document.createElement('td');
            dateCell.className = 'px-lg py-md text-sm text-text-secondary';
            dateCell.textContent = formatDate(notice.createdAt);
            const notificationCell = document.createElement('td');
            notificationCell.className = 'px-lg py-md text-sm text-text-secondary';
            notificationCell.textContent = formatNotificationSentAt(notice.notificationSentAt);
            row.append(titleCell, dateCell, notificationCell);
            tableBody.appendChild(row);
        });
        element('emptyMessage').hidden = notices.length !== 0;
    }

    async function loadNotices(page = 1, canCorrectPage = false) {
        const request = ++listRequest;
        currentPage = page;
        element('listLoading').hidden = false;
        element('listError').hidden = true;
        element('emptyMessage').hidden = true;
        tableBody.replaceChildren();
        element('totalCountInfo').textContent = '';
        try {
            const result = await API.getNotices(page);
            if (request !== listRequest) return;
            if (canCorrectPage && page > Math.max(1, result.totalPages)) {
                return await loadNotices(Math.max(1, result.totalPages));
            }
            currentPage = result.currentPage;
            renderNotices(result.notices);
            element('totalCountInfo').textContent = `전체 ${result.totalCount.toLocaleString()}개`;
            PaginationUtil.render(element('pagination'), result.currentPage, result.totalPages,
                result.totalCount, pageNumber => {
                    if (!isSubmitting) loadNotices(pageNumber);
                });
        } catch (error) {
            if (request !== listRequest) return;
            element('listErrorMessage').textContent = error.message || '공지를 불러오지 못했습니다.';
            element('listError').hidden = false;
        } finally {
            if (request === listRequest) element('listLoading').hidden = true;
        }
    }

    function updateActions() {
        element('sendNotificationBtn').disabled = isSubmitting || !loadedNotice;
        element('editNoticeBtn').disabled = isSubmitting || !loadedNotice;
        element('deleteNoticeBtn').disabled = isSubmitting || !loadedNotice;
    }

    function setSubmitting(isBusy) {
        isSubmitting = isBusy;
        submitButton.disabled = isBusy;
        titleInput.disabled = isBusy;
        bodyInput.disabled = isBusy;
        submitNotificationButton.disabled = isBusy;
        notificationTitleInput.disabled = isBusy;
        notificationBodyInput.disabled = isBusy;
        ['openCreateBtn', 'retryListBtn', 'retryDetailBtn'].forEach(id => {
            element(id).disabled = isBusy;
        });
        document.querySelectorAll('[data-close]').forEach(button => {
            button.disabled = isBusy;
        });
        updateActions();
    }

    function openForm(notice = null) {
        if (isSubmitting) return;
        formMode = notice ? 'edit' : 'create';
        editingNoticeId = notice ? notice.id : null;
        form.reset();
        titleInput.value = notice ? notice.title : '';
        bodyInput.value = notice ? notice.body : '';
        // 입력 요소가 줄바꿈을 정리한 뒤의 값을 기준으로 사용자 변경을 비교한다.
        initialFormValues = {title: titleInput.value, body: bodyInput.value};
        const label = notice ? '공지 수정' : '공지 작성';
        element('createModalTitle').textContent = label;
        element('closeNoticeFormBtn').setAttribute('aria-label', `${label} 닫기`);
        submitButton.textContent = notice ? '수정 저장' : '등록';
        element('createError').hidden = true;
        updateCharacterCounts();
        openModal(createModal);
    }

    function renderDetail(notice) {
        loadedNotice = notice;
        currentNoticeId = notice.id;
        element('detailTitle').textContent = notice.title;
        element('detailBody').textContent = notice.body;
        element('detailDate').textContent = `등록일: ${formatDate(notice.createdAt)}`;
        element('detailNotificationStatus').textContent =
            `알림 발송: ${formatNotificationSentAt(notice.notificationSentAt)}`;
        element('detailLoading').hidden = true;
        element('detailError').hidden = true;
        element('detailContent').hidden = false;
        element('detailActionError').hidden = true;
        updateActions();
    }

    async function loadDetail(noticeId) {
        if (isSubmitting) return;
        loadedNotice = null;
        updateActions();
        element('detailActionError').hidden = true;
        const request = ++detailRequest;
        currentNoticeId = noticeId;
        if (!detailModal.open) openModal(detailModal);
        element('detailContent').hidden = true;
        element('detailError').hidden = true;
        element('detailLoading').hidden = false;
        try {
            const notice = await API.getNoticeDetail(noticeId);
            if (request !== detailRequest || !detailModal.open) return;
            renderDetail(notice);
        } catch (error) {
            if (request !== detailRequest || !detailModal.open) return;
            element('detailErrorMessage').textContent = error.message || '공지를 불러오지 못했습니다.';
            element('detailError').hidden = false;
        } finally {
            if (request === detailRequest) element('detailLoading').hidden = true;
        }
    }

    // 발송 응답을 받지 못했어도 서버에서는 발송됐을 수 있다. 상세의 발송 상태와 발송 창의 안내 문구를 서버 값으로 맞춘다.
    // 입력한 제목과 본문은 건드리지 않는다. 다시 조회하지 못하면 화면을 그대로 둔다(발송 오류는 이미 표시했다).
    async function refreshDetailAfterSendFailure(noticeId) {
        try {
            const notice = await API.getNoticeDetail(noticeId);
            if (!detailModal.open || currentNoticeId !== noticeId) return;
            renderDetail(notice);
            element('sendGuide').textContent = notificationGuide(notice);
        } catch (error) {
            // 화면을 그대로 둔다.
        }
    }

    tableBody.addEventListener('click', event => {
        const button = event.target.closest('[data-notice-id]');
        if (button && !isSubmitting) loadDetail(button.dataset.noticeId);
    });
    element('retryListBtn').addEventListener('click', () => {
        if (!isSubmitting) loadNotices(currentPage);
    });
    element('retryDetailBtn').addEventListener('click', () => loadDetail(currentNoticeId));
    element('openCreateBtn').addEventListener('click', () => {
        openForm();
    });
    element('logoutBtn').addEventListener('click', () => Auth.logout());

    // 알림 문구는 관리자가 직접 쓴다. 제목칸은 공지 제목으로 채워 두고 본문칸은 비워 둔다.
    element('sendNotificationBtn').addEventListener('click', () => {
        if (isSubmitting || !loadedNotice) return;
        notificationForm.reset();
        notificationTitleInput.value = loadedNotice.title;
        element('sendGuide').textContent = notificationGuide(loadedNotice);
        element('sendError').hidden = true;
        updateNotificationCharacterCounts();
        openModal(sendModal);
    });

    notificationForm.addEventListener('submit', async event => {
        event.preventDefault();
        if (isSubmitting || !loadedNotice) return;
        const notice = loadedNotice;
        const title = notificationTitleInput.value;
        const body = notificationBodyInput.value;
        setSubmitting(true);
        detailRequest++;
        submitNotificationButton.textContent = '발송 중...';
        element('sendError').hidden = true;
        try {
            const result = await API.sendNoticeNotification(notice.id, title, body);
            sendModal.close();
            // 발송 중에 상세 모달이 닫혔다면(Esc를 연달아 누른 경우) 닫힌 모달에 상태를 다시 채우지 않는다.
            if (detailModal.open) renderDetail({...notice, notificationSentAt: result.notificationSentAt});
            await loadNotices(currentPage);
            showToast(result.createdCount > 0
                ? `호스트 ${result.createdCount.toLocaleString('ko-KR')}명에게 알림을 보냈습니다.`
                : '새로 알림을 받을 호스트가 없습니다.');
        } catch (error) {
            const message = error.message || '알림 발송에 실패했습니다. 다시 시도해주세요.';
            if (sendModal.open) {
                element('sendError').textContent = message;
                element('sendError').hidden = false;
            } else {
                showToast(message, 'error');
            }
            // 응답 시간 초과 뒤 서버에서 커밋됐거나 다른 관리자가 공지를 삭제했을 수 있으므로 목록과 상세를 다시 맞춘다.
            await loadNotices(currentPage, true);
            await refreshDetailAfterSendFailure(notice.id);
        } finally {
            setSubmitting(false);
            submitNotificationButton.textContent = '발송';
            // 발송 창이 닫힐 때는 발송 버튼이 비활성이라 브라우저가 포커스를 되돌리지 못하므로 직접 옮긴다.
            if (detailModal.open && !sendModal.open) element('sendNotificationBtn').focus();
        }
    });
    element('editNoticeBtn').addEventListener('click', () => {
        if (loadedNotice && !isSubmitting) openForm(loadedNotice);
    });
    element('deleteNoticeBtn').addEventListener('click', async () => {
        if (isSubmitting || !loadedNotice) return;
        if (!window.confirm('이 공지를 삭제하시겠습니까?')) return;
        const noticeId = loadedNotice.id;
        setSubmitting(true);
        detailRequest++;
        element('detailActionError').hidden = true;
        try {
            await API.deleteNotice(noticeId);
            loadedNotice = null;
            currentNoticeId = null;
            detailModal.close();
            await loadNotices(currentPage, true);
            showToast('공지가 삭제되었습니다.');
        } catch (error) {
            element('detailActionError').textContent = error.message || '공지 삭제에 실패했습니다. 다시 시도해주세요.';
            element('detailActionError').hidden = false;
        } finally {
            setSubmitting(false);
        }
    });

    form.addEventListener('submit', async event => {
        event.preventDefault();
        if (isSubmitting) return;
        const isEditing = formMode === 'edit';
        const noticeId = editingNoticeId;
        setSubmitting(true);
        detailRequest++;
        submitButton.textContent = isEditing ? '저장 중...' : '등록 중...';
        element('createError').hidden = true;
        try {
            const changes = {};
            if (titleInput.value !== initialFormValues.title) {
                changes.title = titleInput.value;
            }
            if (bodyInput.value !== initialFormValues.body) {
                changes.body = bodyInput.value;
            }
            const notice = isEditing
                ? await API.updateNotice(noticeId, changes)
                : await API.createNotice(titleInput.value, bodyInput.value);
            form.reset();
            editingNoticeId = null;
            updateCharacterCounts();
            createModal.close();
            await loadNotices(isEditing ? currentPage : 1);
            renderDetail(notice);
            if (!detailModal.open) openModal(detailModal);
            showToast(isEditing ? '공지가 수정되었습니다.' : '공지가 등록되었습니다.');
        } catch (error) {
            element('createError').textContent = error.message ||
                (isEditing ? '공지 수정에 실패했습니다. 다시 시도해주세요.' : '공지 등록에 실패했습니다. 다시 시도해주세요.');
            element('createError').hidden = false;
        } finally {
            setSubmitting(false);
            submitButton.textContent = isEditing ? '수정 저장' : '등록';
        }
    });

    updateCharacterCounts();
    loadNotices();
});
