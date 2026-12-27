package com.social.bookshare.service;

import java.time.Clock;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import com.social.bookshare.repository.LoanApplicationRepository;

@Service
public class LoanApplicationExpirySweep {
    private final LoanApplicationRepository applications;
    private final LoanApplicationExpiryService expiry;
    private final Clock clock;
    public LoanApplicationExpirySweep(LoanApplicationRepository applications, LoanApplicationExpiryService expiry, Clock clock) {
        this.applications=applications; this.expiry=expiry; this.clock=clock;
    }
    public int runBatch() {
        int count=0;
        for (Long bookId : applications.findExpiredBookIds(clock.instant(), PageRequest.of(0,100))) count+=expiry.expireBook(bookId);
        return count;
    }
}
