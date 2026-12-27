package com.social.bookshare.service;

import java.time.*;
import java.util.Map;
import com.social.bookshare.domain.User;
import com.social.bookshare.dto.NotificationMessage;
import com.social.bookshare.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoanPickupExpiryService {
    private final UserBookRepository books;
    private final LoanHistoryRepository histories;
    private final NotificationOutboxService outbox;
    private final Clock clock;
    public LoanPickupExpiryService(UserBookRepository books,LoanHistoryRepository histories,NotificationOutboxService outbox,Clock clock) {
        this.books=books; this.histories=histories; this.outbox=outbox; this.clock=clock;
    }
    @Transactional
    public boolean expireBook(Long bookId) {
        if(books.findByIdForUpdate(bookId).isEmpty()) return false;
        var contract=histories.findApprovedForUpdate(bookId).orElse(null);
        var now=clock.instant();
        if(contract==null || !contract.expirePickup(now)) return false;
        for(User receiver:java.util.List.of(contract.getOwner(),contract.getLoaner())) {
            outbox.enqueue(NotificationMessage.builder().receiverId(receiver.getId()).type("LOAN:PICKUP:EXPIRED")
                    .content(Map.of("title",contract.getUserBook().getBook().getTitle(),"userBookId",bookId.toString(),
                            "loanHistoryId",contract.getId().toString()))
                    .timestamp(LocalDateTime.ofInstant(now,ZoneId.of("Asia/Seoul"))).build());
        }
        return true;
    }
}
