package com.forgather.back_office.repository.jpa;

import com.forgather.back_office.repository.AdminGuestBookRepository;
import com.forgather.back_office.repository.ReadOnlyRepository;
import com.forgather.domain.guestbook.model.GuestBookCard;

public interface AdminGuestBookJpaRepository
    extends ReadOnlyRepository<GuestBookCard, Long>, AdminGuestBookRepository {
}
