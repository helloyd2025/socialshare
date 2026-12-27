package com.social.bookshare.service;

import java.time.Clock;
import com.social.bookshare.repository.NotificationOutboxRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
public class NotificationOutboxDispatcher {
    private final NotificationOutboxRepository records;
    private final NotificationOutboxDelivery delivery;
    private final Clock clock;
    public NotificationOutboxDispatcher(NotificationOutboxRepository records,NotificationOutboxDelivery delivery,Clock clock) {
        this.records=records; this.delivery=delivery; this.clock=clock;
    }
    public int dispatchBatch() {
        int sent=0;
        for(String id:records.findDueIds(clock.instant(),PageRequest.of(0,100))) if(delivery.deliver(id)) sent++;
        return sent;
    }
}
