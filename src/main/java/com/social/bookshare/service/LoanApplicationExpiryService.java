package com.social.bookshare.service;

import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.social.bookshare.repository.*;

@Service
public class LoanApplicationExpiryService {
    private final UserBookRepository books;
    private final LoanApplicationRepository applications;
    private final Clock clock;
    public LoanApplicationExpiryService(UserBookRepository books, LoanApplicationRepository applications, Clock clock) {
        this.books=books; this.applications=applications; this.clock=clock;
    }
    @Transactional
    public int expireBook(Long bookId) {
        if (books.findByIdForUpdate(bookId).isEmpty()) return 0;
        var now=clock.instant();
        int expired=0;
        for (var application : applications.findPendingForUpdate(bookId)) {
            if (application.expire(now)) expired++;
        }
        return expired;
    }
}
