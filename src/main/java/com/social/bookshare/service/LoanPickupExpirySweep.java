package com.social.bookshare.service;

import java.time.Clock;
import com.social.bookshare.repository.LoanHistoryRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
public class LoanPickupExpirySweep {
    private final LoanHistoryRepository histories;
    private final LoanPickupExpiryService expiry;
    private final Clock clock;
    public LoanPickupExpirySweep(LoanHistoryRepository histories,LoanPickupExpiryService expiry,Clock clock) {
        this.histories=histories; this.expiry=expiry; this.clock=clock;
    }
    public int runBatch() {
        int count=0;
        for(Long book:histories.findExpiredPickupBookIds(clock.instant(),PageRequest.of(0,100))) if(expiry.expireBook(book)) count++;
        return count;
    }
}
