package com.social.bookshare.service;

import java.time.Clock;
import java.util.UUID;
import com.social.bookshare.domain.NotificationOutbox;
import com.social.bookshare.dto.NotificationMessage;
import com.social.bookshare.repository.NotificationOutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class NotificationOutboxService {
    private final NotificationOutboxRepository records;
    private final NotificationPayloadCodec codec;
    private final Clock clock;
    public NotificationOutboxService(NotificationOutboxRepository records,NotificationPayloadCodec codec,Clock clock) {
        this.records=records; this.codec=codec; this.clock=clock;
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public String enqueue(NotificationMessage message) {
        String id=UUID.randomUUID().toString(); message.setEventId(id);
        records.save(NotificationOutbox.create(id,codec.encode(message),clock.instant()));
        return id;
    }
}
