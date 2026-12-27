package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class NotificationOutboxTest {
    @Test void retriesBackOffAndSentRecordIsNotDueAgain() {
        var now=Instant.parse("2026-12-19T00:00:00Z");
        var event=NotificationOutbox.create("event-id","payload",now);
        event.failed(now,new IllegalStateException());
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.isDue(now.plusSeconds(4))).isFalse();
        assertThat(event.isDue(now.plusSeconds(5))).isTrue();
        event.failed(now.plusSeconds(5),new IllegalStateException());
        assertThat(event.getNextAttemptAt()).isEqualTo(now.plusSeconds(15));
        for(int i=0;i<20;i++) event.failed(now,new IllegalStateException());
        assertThat(event.getNextAttemptAt()).isEqualTo(now.plusSeconds(3600));
        event.sent(now.plusSeconds(3600));
        assertThat(event.getStatus()).isEqualTo(NotificationOutbox.Status.SENT);
        assertThat(event.isDue(now.plusSeconds(7200))).isFalse();
        assertThat(event.getId()).isEqualTo("event-id");
    }
}
