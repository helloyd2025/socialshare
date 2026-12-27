package com.social.bookshare.domain;

import java.time.Instant;
import java.time.Clock;
import java.time.Duration;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;

import com.social.bookshare.config.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;

@Entity
@Table(name = "loan_histories")
public class LoanHistory extends BaseEntity {
    @jakarta.persistence.Embedded private MeetingAgreement meeting = new MeetingAgreement();
    public MeetingAgreement getMeeting() { if(meeting==null) meeting=new MeetingAgreement(); return meeting; }

	protected LoanHistory() {}

	private LoanHistory(Builder builder) {
		this.userBook = builder.userBook;
		this.loaner = builder.loaner;
		this.loanDays = builder.loanDays;
        this.owner = builder.owner != null ? builder.owner : builder.userBook == null ? null : builder.userBook.getOwner();
		this.loanStatus = builder.loanStatus;
        if (loanStatus == LoanStatus.APPROVED && builder.approvedAt == null)
            throw new IllegalArgumentException("Approval time is required for new approvals");
        this.approvedAt = builder.approvedAt;
        this.pickupExpiresAt = approvedAt == null ? null : approvedAt.plus(Duration.ofHours(72));
	}

	@Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_book_id", referencedColumnName = "id", nullable = false)
    private UserBook userBook;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "loaner_id", referencedColumnName = "id", nullable = false)
    private User loaner;

    @Column(name = "loan_date")
    private Instant loanDate;

    @Min(value = 1)
    @Column(name = "loan_days")
    private Integer loanDays;

    @Column(name = "return_date")
    private Instant returnDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "loan_status", length = 20, nullable = false)
    private LoanStatus loanStatus = LoanStatus.APPROVED;

    public enum LoanStatus {
        LOANED, RETURNED, CANCELED, REJECTED, PREOCCUPIED, APPROVED, EXPIRED
    }

    @Column(name = "due_date")
    private Instant dueDate;
    @Column(nullable = false)
    private int extensionCount;
    private Instant approvedAt;
    private Instant pickupExpiresAt;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    public void confirmLoan(Clock clock) {
        if (loanStatus != LoanStatus.APPROVED || userBook.getShareType() != ShareType.RENT)
            throw new IllegalStateException("Contract must be approved for a RENT book");
        new SharingPolicy(userBook.getShareType(), userBook.getLoanPeriodDays());
        Instant now = clock.instant();
        if (pickupExpiresAt == null || !now.isBefore(pickupExpiresAt) || (approvedAt != null && now.isBefore(approvedAt)))
            throw new IllegalStateException("Pickup confirmation deadline has passed or time precedes approval");
        loanDays = userBook.getLoanPeriodDays();
        loanDate = now;
        dueDate = loanDate.plus(Duration.ofDays(loanDays));
        loanStatus = LoanStatus.LOANED;
    }
    public void confirmReturn(Clock clock) {
        if (loanStatus != LoanStatus.LOANED) throw new IllegalStateException("Contract is not on loan");
        Instant now = clock.instant();
        if (now.isBefore(loanDate)) throw new IllegalStateException("Return cannot precede loan");
        returnDate = now;
        loanStatus = LoanStatus.RETURNED;
    }
    public void cancelBeforePickup() {
        if (loanStatus != LoanStatus.APPROVED) throw new IllegalStateException("Only an approved loan can be canceled");
        userBook.voidLoan(); loanStatus = LoanStatus.CANCELED;
    }
    public void voidLoan() {
        if (loanStatus != LoanStatus.APPROVED) throw new IllegalStateException("Contract is not awaiting confirmation");
        loanStatus = LoanStatus.REJECTED;
    }
    public boolean isPickupExpired(Instant now) {
        return loanStatus == LoanStatus.APPROVED && pickupExpiresAt != null && !now.isBefore(pickupExpiresAt);
    }
    public boolean expirePickup(Instant now) {
        if (!isPickupExpired(now)) return false;
        if (userBook.getStatus() != UserBook.Status.PENDING_LOAN || !owner.getId().equals(userBook.getOwnerId()))
            throw new IllegalStateException("Approved contract and book state disagree");
        userBook.voidLoan(); loanStatus = LoanStatus.EXPIRED;
        return true;
    }
    public Instant getApprovedAt() { return approvedAt; }
    public Instant getPickupExpiresAt() { return pickupExpiresAt; }
    public boolean isOverdue(Clock clock) {
        return loanStatus == LoanStatus.LOANED && returnDate == null && dueDate != null
                && !clock.instant().isBefore(dueDate);
    }
    private void requireExtendable() {
        if (loanStatus != LoanStatus.LOANED || userBook.getStatus() != UserBook.Status.LOANED
                || dueDate == null || extensionCount != 0)
            throw new IllegalStateException("Contract cannot be extended in its current state");
    }
    public void requireExtensionRequest(Instant now) {
        requireExtendable();
        if (now.isBefore(loanDate)) throw new IllegalStateException("Request cannot precede loan");
        if (!now.isBefore(dueDate)) throw new IllegalStateException("Extension request deadline has passed");
    }
    public void approveExtension(int days) {
        LoanExtension.validateDays(days);
        requireExtendable();
        dueDate = dueDate.plus(Duration.ofDays(days));
        extensionCount++;
    }
    public Instant getDueDate() { return dueDate; }
    public int getExtensionCount() { return extensionCount; }
    public User getOwner() { return owner; }

    // Getters
	public Long getId() { return id; }
	public UserBook getUserBook() { return userBook; }
	public User getLoaner() { return loaner; }
	public Instant getLoanDate() { return loanDate; }
	public Integer getLoanDays() { return loanDays; }
	public Instant getReturnDate() { return returnDate; }
	public LoanStatus getLoanStatus() { return loanStatus; }

	// Builder
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private User owner;
        private Instant approvedAt;
    	private UserBook userBook;
    	private User loaner;
    	private Integer loanDays;
        private LoanStatus loanStatus = LoanStatus.APPROVED;
        public Builder approvedAt(Instant approvedAt) { this.approvedAt = approvedAt; return this; }

        public Builder owner(User owner) {
            this.owner = owner;
            return this;
        }

        public Builder userBook(UserBook userBook) {
        	this.userBook = userBook;
        	return this;
        }

        public Builder loaner(User loaner) {
        	this.loaner = loaner;
        	return this;
        }

        public Builder loanDays(Integer loanDays) {
        	this.loanDays = loanDays;
        	return this;
        }

        public Builder loanStatus(LoanStatus loanStatus) {
        	this.loanStatus = loanStatus;
        	return this;
        }

        public Builder loanStatus(String loanStatus) {
        	this.loanStatus = LoanStatus.valueOf(loanStatus.strip().toUpperCase());
        	return this;
        }

        public LoanHistory build() {
            return new LoanHistory(this);
        }
    }
}
