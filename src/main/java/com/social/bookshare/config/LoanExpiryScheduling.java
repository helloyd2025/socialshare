package com.social.bookshare.config;

import com.social.bookshare.service.LoanApplicationExpirySweep;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnProperty(name="loans.expiry.enabled", havingValue="true", matchIfMissing=true)
public class LoanExpiryScheduling {
    private final LoanApplicationExpirySweep sweep;
    @Scheduled(fixedDelayString="${loans.expiry.scan-delay-ms:60000}")
    public void expireApplications() { sweep.runBatch(); }
    private final com.social.bookshare.service.LoanPickupExpirySweep pickups;
    @org.springframework.beans.factory.annotation.Autowired
    public LoanExpiryScheduling(LoanApplicationExpirySweep sweep,com.social.bookshare.service.LoanPickupExpirySweep pickups) {
        this.sweep=sweep; this.pickups=pickups;
    }
    @Scheduled(fixedDelayString="${loans.expiry.scan-delay-ms:60000}")
    public void expirePickups() { pickups.runBatch(); }
}
