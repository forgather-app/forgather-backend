package com.forgather.back_office.controller;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.forgather.back_office.annotation.Admin;
import com.forgather.back_office.dto.AdminGuestBookDetailResponse;
import com.forgather.back_office.dto.AdminGuestBookResponse;
import com.forgather.back_office.dto.AdminGuestBookSpaceResponse;
import com.forgather.back_office.model.AdminUser;
import com.forgather.back_office.service.AdminGuestBookService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/admin/guestbooks")
@RequiredArgsConstructor
public class AdminGuestBookController {

    private final AdminGuestBookService adminGuestBookService;

    @GetMapping
    public ResponseEntity<AdminGuestBookResponse> getGuestBooks(
        @RequestParam(name = "spaceCode", required = false) String spaceCode,
        @PageableDefault(size = 15) Pageable pageable,
        @Admin AdminUser adminUser
    ) {
        var response = adminGuestBookService.getGuestBooks(spaceCode, pageable);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/spaces")
    public ResponseEntity<List<AdminGuestBookSpaceResponse>> getSpaceOptions(@Admin AdminUser adminUser) {
        var response = adminGuestBookService.getSpaceOptions();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{guestBookId}")
    public ResponseEntity<AdminGuestBookDetailResponse> getGuestBookDetail(
        @PathVariable("guestBookId") Long guestBookId,
        @Admin AdminUser adminUser
    ) {
        var response = adminGuestBookService.getGuestBookDetail(guestBookId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }
}
