package com.social.bookshare.dto.request;

import com.social.bookshare.domain.UserBook.Status;

public class UserBookRegisterRequest {

	private UserBookRegisterRequest(Builder builder) {
		this.locationId = builder.locationId;
		this.bookId = builder.bookId;
		this.comment = builder.comment;
		this.status = builder.status;
        this.shareType = builder.shareType;
        this.loanPeriodDays = builder.loanPeriodDays;
	}

	private Long locationId;
	private Long bookId;
	private String comment;
	private Status status;
    private com.social.bookshare.domain.ShareType shareType;
    private Integer loanPeriodDays;

	public com.social.bookshare.domain.ShareType getShareType() { return shareType; }
    public Integer getLoanPeriodDays() { return loanPeriodDays; }
    // Getters
	public Long getLocationId() { return locationId; }
	public Long getBookId() { return bookId; }
	public String getComment() { return comment; }
	public Status getStatus() { return status; }

	// Builder
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
    	private Long locationId;
    	private Long bookId;
    	private String comment;
    	private Status status;
    private com.social.bookshare.domain.ShareType shareType;
    private Integer loanPeriodDays;

        public Builder shareType(com.social.bookshare.domain.ShareType type) { shareType = type; return this; }
        public Builder loanPeriodDays(Integer days) { loanPeriodDays = days; return this; }
        public Builder locationId(Long locationId) {
    		this.locationId = locationId;
    		return this;
    	}

    	public Builder bookId(Long bookId) {
    		this.bookId = bookId;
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

    	public UserBookRegisterRequest build() {
            return new UserBookRegisterRequest(this);
        }
    }
}
