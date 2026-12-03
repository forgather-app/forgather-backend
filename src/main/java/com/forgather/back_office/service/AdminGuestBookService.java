package com.forgather.back_office.service;

import java.util.Comparator;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.forgather.back_office.dto.AdminGuestBookDetailResponse;
import com.forgather.back_office.dto.AdminGuestBookDetailResponse.PhotoResponse;
import com.forgather.back_office.dto.AdminGuestBookResponse;
import com.forgather.back_office.dto.AdminGuestBookSpaceResponse;
import com.forgather.back_office.dto.AdminGuestBookSummaryResponse;
import com.forgather.back_office.repository.AdminGuestBookRepository;
import com.forgather.domain.guestbook.model.GuestBookCard;
import com.forgather.domain.guestbook.model.GuestBookCardPhoto;
import com.forgather.domain.guestbook.repository.GuestBookCardPhotoRepository;
import com.forgather.domain.upload.domain.ContentsStorage;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminGuestBookService {

    private final AdminGuestBookRepository adminGuestBookRepository;
    private final GuestBookCardPhotoRepository photoRepository;
    private final ContentsStorage contentsStorage;

    public AdminGuestBookResponse getGuestBooks(String spaceCode, Pageable pageable) {
        String filter = StringUtils.hasText(spaceCode) ? spaceCode.strip() : null;
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        Page<AdminGuestBookSummaryResponse> guestBooks = adminGuestBookRepository.findAllActive(filter, page);
        return AdminGuestBookResponse.from(guestBooks);
    }

    public AdminGuestBookDetailResponse getGuestBookDetail(Long guestBookId) {
        GuestBookCard guestBook = adminGuestBookRepository.getActiveByIdWithSpaceOrThrow(guestBookId);
        List<PhotoResponse> photos = photoRepository.findAllByGuestBookCardAndDeletedAtIsNull(guestBook).stream()
            .sorted(Comparator.comparing(GuestBookCardPhoto::getId))
            .map(photo -> new PhotoResponse(photo.getOriginalName(), contentsStorage.issueReadUrl(photo.getPath())))
            .toList();
        return AdminGuestBookDetailResponse.of(guestBook, photos);
    }

    public List<AdminGuestBookSpaceResponse> getSpaceOptions() {
        return adminGuestBookRepository.findAllActiveSpaceOptions();
    }
}
