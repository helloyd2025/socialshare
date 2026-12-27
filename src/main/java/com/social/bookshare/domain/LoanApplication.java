package com.social.bookshare.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import jakarta.persistence.*;

@Entity
@Table(name = "loan_applications")
public class LoanApplication {
    public enum Status { REQUESTED, APPROVED, REJECTED, CANCELED, EXPIRED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_book_id", nullable = false)
    private UserBook userBook;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "applicant_id", nullable = false)
    private User applicant;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name="owner_id", nullable=false)
    private User owner;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private Status status;
    @Column(nullable = false)
    private Instant requestedAt;
    @Column(nullable = false)
    private Instant expiresAt;
    private Instant processedAt;
    @Version
    private long version;

    protected LoanApplication() {}

    public static LoanApplication request(UserBook book, User applicant, Instant now) {
        LoanApplication application = new LoanApplication();
        application.userBook = Objects.requireNonNull(book, "Book is required");
        application.applicant = Objects.requireNonNull(applicant, "Applicant is required");
        application.owner = book.getOwner();
        application.requestedAt = Objects.requireNonNull(now, "Request time is required");
        application.expiresAt = now.plus(Duration.ofDays(3));
        application.status = Status.REQUESTED;
        return application;
    }

    public void approve(Instant now) { process(Status.APPROVED, now); }
    public void reject(Instant now) { process(Status.REJECTED, now); }
    public void cancel(Instant now) { process(Status.CANCELED, now); }

    private void process(Status target, Instant now) {
        Objects.requireNonNull(now, "Processing time is required");
        if (status != Status.REQUESTED || now.isBefore(requestedAt) || !now.isBefore(expiresAt)) {
            throw new IllegalStateException("Application is not pending or has expired");
        }
        status = target;
        processedAt = now;
    }

    public boolean expire(Instant now) {
        Objects.requireNonNull(now, "Expiry time is required");
        if (status != Status.REQUESTED || now.isBefore(expiresAt)) return false;
        status = Status.EXPIRED;
        processedAt = now;
        return true;
    }

    public User getOwner() { return owner; }
    public Long getId() { return id; }
    public UserBook getUserBook() { return userBook; }
    public User getApplicant() { return applicant; }
    public Status getStatus() { return status; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getProcessedAt() { return processedAt; }
}
