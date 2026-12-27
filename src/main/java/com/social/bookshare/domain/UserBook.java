package com.social.bookshare.domain;

import com.social.bookshare.config.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_books")
public class UserBook extends BaseEntity {

	protected UserBook() {}

	private UserBook(Builder builder) {
		this.id = builder.id;
		this.owner = builder.owner;
		this.location = builder.location;
		this.book = builder.book;
		this.comment = builder.comment;
		this.status = builder.status;
        this.shareType = builder.shareType;
        this.loanPeriodDays = builder.loanPeriodDays;
        this.handoffPlace = builder.handoffPlace;
        new SharingPolicy(shareType, loanPeriodDays);
	}

	@Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "owner_id", referencedColumnName = "id", nullable = false)
	private User owner;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "location_id", referencedColumnName = "id", nullable = false)
	private Location location;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "book_id", referencedColumnName = "id", nullable = false)
    private Book book;

	@Column(columnDefinition = "TEXT")
	private String comment;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private Status status = Status.AVAILABLE;

	@Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShareType shareType;
    private Integer loanPeriodDays;
    @jakarta.persistence.Embedded private HandoffPlace handoffPlace;
    // Private source: never included in public search/transaction responses.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handoff_source_place_id")
    private SavedPlace handoffSource;
    public SavedPlace getHandoffSource() { return handoffSource; }
    public void linkHandoffSource(SavedPlace source) {
        if (isOccupied()) throw new IllegalStateException("Book has an active transaction");
        if (source == null || !java.util.Objects.equals(source.getUserId(),getOwnerId())
            || source.getPlace().getVisibility()!=HandoffPlace.Visibility.PUBLIC)
            throw new IllegalArgumentException("An owned exact source is required");
        handoffSource=source;
    }

    public enum Status {
		AVAILABLE, 
		PENDING_LOAN, LOANED, PENDING_RETURN, // Occupied
		PENDING_GIVEAWAY, HIDDEN, EXPIRED, BANNED
	}

	public void updateUserBook(Location location, String comment, Status status) {
		if (isOccupied()) throw new IllegalStateException("Book has an active transaction");
        validateEditableStatus(status);
        this.location = location;
		this.comment = comment;
		this.status = status;
	}

	public boolean isOccupied() {
		return status == Status.PENDING_GIVEAWAY || status == Status.PENDING_LOAN || status == Status.LOANED || status == Status.PENDING_RETURN;
	}

	// Markers
	public void changeSharingPolicy(ShareType type, Integer days) {
        if (isOccupied()) throw new IllegalStateException("Book has an active transaction");
        new SharingPolicy(type, days);
        shareType = type;
        loanPeriodDays = days;
    }
    public static void validateEditableStatus(Status status) {
        if (status != Status.AVAILABLE && status != Status.HIDDEN)
            throw new IllegalArgumentException("Only AVAILABLE or HIDDEN can be set directly");
    }
    public HandoffPlace getHandoffPlace() { return handoffPlace; }
    public void changeHandoffPlace(HandoffPlace place) {
        if (isOccupied()) throw new IllegalStateException("Book has an active transaction");
        handoffPlace = java.util.Objects.requireNonNull(place);
    }
    public ShareType getShareType() { return shareType; }
    public Integer getLoanPeriodDays() { return loanPeriodDays; }

    public void requireAvailableGiveaway() {
        if (shareType != ShareType.GIVEAWAY || status != Status.AVAILABLE)
            throw new IllegalStateException("Book is not available for giveaway");
    }
    public void approveGiveaway() {
        requireAvailableGiveaway();
        status = Status.PENDING_GIVEAWAY;
    }
    void cancelGiveaway() {
        requirePendingGiveaway();
        status = Status.HIDDEN;
    }
    void transferOwnership(User giver, User receiver, Location receiverLocation) {
        requirePendingGiveaway();
        if (giver == null || giver.getId() == null || !giver.getId().equals(getOwnerId()))
            throw new IllegalStateException("Giveaway giver no longer owns this book");
        if (receiver == null || receiver.getId() == null || receiver.getId().equals(getOwnerId()))
            throw new IllegalStateException("Giveaway receiver must be a different persisted user");
        if (receiverLocation == null || !receiverLocation.isActive()
                || !receiver.getId().equals(receiverLocation.getUserId()))
            throw new IllegalStateException("Receiver location must be active and owned by receiver");
        handoffPlace = null;
        handoffSource = null;
        owner = receiver;
        location = receiverLocation;
        status = Status.HIDDEN;
    }
    private void requirePendingGiveaway() {
        if (shareType != ShareType.GIVEAWAY || status != Status.PENDING_GIVEAWAY)
            throw new IllegalStateException("Book has no active giveaway");
    }

    public void approveLoan() {
        if (shareType != ShareType.RENT) throw new IllegalStateException("Only RENT books can be loaned");
		if (this.status != Status.AVAILABLE) throw new IllegalStateException("Unavailable book");
		this.status = Status.PENDING_LOAN;
	}
	public void confirmLoan() {
		if (this.status != Status.PENDING_LOAN) throw new IllegalStateException("Unapproved book");
		this.status = Status.LOANED;
	}
	public void voidLoan() { // Invalidation policy in case the loaner give up pickup
		if (this.status != Status.PENDING_LOAN) throw new IllegalStateException("You cannot void at this level");
		this.status = Status.AVAILABLE;
	}
	public void requestReturn() {
		if (this.status != Status.LOANED) throw new IllegalStateException("Book is not loaned");
		this.status = Status.PENDING_RETURN;
	}
	public void confirmReturn() {
		if (this.status != Status.PENDING_RETURN) throw new IllegalStateException("Not ready to return");
		this.status = Status.AVAILABLE;
	}
	public void cancelReturnRequest() {
		if (this.status != Status.PENDING_RETURN) throw new IllegalStateException("Book is not pending return");
		this.status = Status.LOANED;
	}

	// Getters
	public Long getId() { return id; }
	public User getOwner() { return owner; }
	public Long getOwnerId() { return (owner != null) ? owner.getId() : null; }
	public Location getLocation() { return location; }
	public Long getLocationId() { return (location != null) ? location.getId() : null; }
	public Book getBook() { return book; }
	public String getIsbn13() { return (book != null) ? book.getIsbn13() : null; }
	public String getComment() { return comment; }
	public Status getStatus() { return status; }

	// Builder
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
    	private Long id;
    	private User owner;
    	private Location location;
    	private Book book;
    	private String comment;
        private Status status = Status.AVAILABLE;
        private ShareType shareType;
        private Integer loanPeriodDays;
    private HandoffPlace handoffPlace;

        public Builder handoffPlace(HandoffPlace place) { this.handoffPlace = place; return this; }
        public Builder shareType(ShareType type) { this.shareType = type; return this; }
        public Builder loanPeriodDays(Integer days) { this.loanPeriodDays = days; return this; }

        public Builder id(Long id) {
            this.id = id;
            return this;
        }

    	public Builder owner(User owner) {
            this.owner = owner;
            return this;
        }

    	public Builder location(Location location) {
    		this.location = location;
    		return this;
    	}

    	public Builder book(Book book) {
    		this.book = book;
    		return this;
    	}

    	public Builder comment(String comment) {
            this.comment = comment;
            return this;
        }

    	public Builder status(Status status) {
            this.status = status;
            return this;
        }

    	public Builder status(String status) {
            this.status = Status.valueOf(status.strip().toUpperCase());
            return this;
        }

    	public UserBook build() {
            return new UserBook(this);
        }
    }
}
