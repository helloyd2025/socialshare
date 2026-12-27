package com.social.bookshare.service;

import java.time.Clock;
import com.social.bookshare.repository.NotificationOutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class NotificationOutboxDelivery {
    private final NotificationOutboxRepository records;
    private final NotificationPayloadCodec codec;
    private final NotificationService notifications;
    private final Clock clock;
    public NotificationOutboxDelivery(NotificationOutboxRepository records,NotificationPayloadCodec codec,NotificationService notifications,Clock clock) {
        this.records=records; this.codec=codec; this.notifications=notifications; this.clock=clock;
    }
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public boolean deliver(String id) {
        var item=records.findForUpdate(id).orElse(null);
        if (item==null || !item.isDue(clock.instant())) return false;
        try {
            notifications.sendNotification(codec.decode(item.getPayload()));
            item.sent(clock.instant()); return true;
        } catch(RuntimeException error) {
            item.failed(clock.instant(),error);
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("Notification outbox delivery failed: event={}, attempts={}, error={}",
                    id,item.getAttempts(),error.getClass().getSimpleName());
            return false;
        }
    }
}
