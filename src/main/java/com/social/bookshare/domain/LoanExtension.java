package com.social.bookshare.domain;

import java.time.Instant;
import jakarta.persistence.*;

@Entity
@Table(name="loan_extensions")
public class LoanExtension {
    public enum Status { REQUESTED, APPROVED, REJECTED, CANCELED }
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(name="loan_history_id",nullable=false)
    private LoanHistory loanHistory;
    @Column(nullable=false) private int requestedDays;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20)
    private Status status;
    @Column(nullable=false) private Instant requestedAt;
    private Instant processedAt;
    @Column(length=1000) private String comment;
    @Version private long version;

    protected LoanExtension() {}
    public static LoanExtension request(LoanHistory contract,int days,String comment,Instant now) {
        validateDays(days);
        if(comment!=null && comment.length()>1000) throw new IllegalArgumentException("Comment must be at most 1000 characters");
        contract.requireExtensionRequest(now);
        var extension=new LoanExtension();
        extension.loanHistory=contract; extension.requestedDays=days; extension.comment=comment;
        extension.requestedAt=now; extension.status=Status.REQUESTED;
        return extension;
    }
    public static void validateDays(int days) {
        if(days<1 || days>14) throw new IllegalArgumentException("requestedDays must be between 1 and 14");
    }
    public void requirePending(Instant now) {
        if(status!=Status.REQUESTED) throw new IllegalStateException("Extension has already been processed");
        if(now.isBefore(requestedAt)) throw new IllegalStateException("Processing cannot precede request");
    }
    public void approve(Instant now) {
        requirePending(now);
        loanHistory.approveExtension(requestedDays);
        status=Status.APPROVED; processedAt=now;
    }
    public void reject(Instant now) { finish(Status.REJECTED,now); }
    public void cancel(Instant now) { finish(Status.CANCELED,now); }
    private void finish(Status next,Instant now) { requirePending(now); status=next; processedAt=now; }
    public Long getId() { return id; }
    public LoanHistory getLoanHistory() { return loanHistory; }
    public int getRequestedDays() { return requestedDays; }
    public Status getStatus() { return status; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getProcessedAt() { return processedAt; }
    public String getComment() { return comment; }
}
