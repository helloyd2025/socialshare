package com.social.bookshare.domain;

import java.time.Instant;
import jakarta.persistence.*;

@Entity
@Table(name="notification_outbox")
public class NotificationOutbox {
    public enum Status { PENDING, SENT }
    @Id @Column(length=36) private String id;
    @Column(nullable=false, columnDefinition="TEXT") private String payload;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=10) private Status status;
    @Column(nullable=false) private int attempts;
    @Column(nullable=false) private Instant createdAt;
    @Column(nullable=false) private Instant nextAttemptAt;
    private Instant sentAt;
    @Column(length=255) private String lastError;
    protected NotificationOutbox() {}
    public static NotificationOutbox create(String id,String payload,Instant now) {
        var item=new NotificationOutbox(); item.id=id; item.payload=payload;
        item.status=Status.PENDING; item.createdAt=now; item.nextAttemptAt=now;
        return item;
    }
    public boolean isDue(Instant now) { return status==Status.PENDING && !now.isBefore(nextAttemptAt); }
    public void sent(Instant now) { attempts++; status=Status.SENT; sentAt=now; lastError=null; }
    public void failed(Instant now,RuntimeException error) {
        attempts++;
        nextAttemptAt=now.plusSeconds(Math.min(3600L,5L*(1L<<Math.min(attempts-1,10))));
        lastError=error.getClass().getSimpleName();
    }
    public String getId() { return id; }
    public String getPayload() { return payload; }
    public Status getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Instant getSentAt() { return sentAt; }
}
