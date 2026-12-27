package com.social.bookshare.config;

import com.social.bookshare.service.NotificationOutboxDispatcher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnProperty(name="notifications.outbox.enabled",havingValue="true",matchIfMissing=true)
public class NotificationOutboxScheduling {
    private final NotificationOutboxDispatcher dispatcher;
    public NotificationOutboxScheduling(NotificationOutboxDispatcher dispatcher) { this.dispatcher=dispatcher; }
    @Scheduled(fixedDelayString="${notifications.outbox.scan-delay-ms:5000}")
    public void deliver() { dispatcher.dispatchBatch(); }
}
