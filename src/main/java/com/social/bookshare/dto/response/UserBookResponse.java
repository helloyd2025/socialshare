package com.social.bookshare.dto.response;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.social.bookshare.domain.Book;
import com.social.bookshare.domain.Location;
import com.social.bookshare.domain.UserBook.Status;

public class UserBookResponse {

	private UserBookResponse(Builder builder) {
		Location location = builder.location;
		Book book = builder.book;

		this.id = builder.id;
        this.locationId = location.getId();
		this.lon = location.getLocation().getX();
		this.lat = location.getLocation().getY();
		this.isbn13 = book.getIsbn13();
		this.title = book.getTitle();
		this.volume = book.getVolume();
		this.className = String.valueOf(book.getClassName());
		this.author = book.getAuthor();
		this.publisher = book.getPublisher();
		this.imageURL = book.getImageURL();
		this.comment = builder.comment;
		this.status = String.valueOf(builder.status);
		this.updatedAt = builder.updatedAt;
        this.shareType = builder.shareType;
        this.loanPeriodDays = builder.loanPeriodDays;
        this.handoffPlace = builder.handoffPlace;
        this.handoffSourcePlace = builder.handoffSourcePlace;
        this.handoffSourcePlaceId = builder.handoffSourcePlaceId;
	}

	private Long handoffSourcePlaceId;
    private com.social.bookshare.domain.HandoffPlace handoffSourcePlace;
    private com.social.bookshare.domain.HandoffPlace handoffPlace;
    public Long getHandoffSourcePlaceId() { return handoffSourcePlaceId; }
    public com.social.bookshare.domain.HandoffPlace getHandoffSourcePlace() { return handoffSourcePlace; }
    public com.social.bookshare.domain.HandoffPlace getHandoffPlace() { return handoffPlace; }
    private Long id;
    private Long locationId;
    public Long getLocationId() { return locationId; }
	private double lon;
	private double lat;
	private String isbn13;
	private String title;
	private Short volume;
	private String className;
	private String author;
	private String publisher;
	private String imageURL;
	private String comment;
	private String status;
    private com.social.bookshare.domain.ShareType shareType;
    private Integer loanPeriodDays;
    public com.social.bookshare.domain.ShareType getShareType() { return shareType; }
    public Integer getLoanPeriodDays() { return loanPeriodDays; }

	@JsonProperty("updated_at")
	private LocalDateTime updatedAt;

	// Getters
	public Long getId() { return id; }
	public double getLon() { return lon; }
	public double getLat() { return lat; }
	public String getIsbn13() { return isbn13; }
	public String getTitle() { return title; }
	public Short getVolume() { return volume; }
	public String getClassName() { return className; }
	public String getAuthor() { return author; }
	public String getPublisher() { return publisher; }
	public String getImageURL() { return imageURL; }
	public String getComment() { return comment; }
	public String getStatus() { return status; }
	public LocalDateTime getUpdatedAt() { return updatedAt; }

	//Builder
	public static Builder builder() {
        return new Builder();
    }

	public static class Builder {
		private Long handoffSourcePlaceId;
    private com.social.bookshare.domain.HandoffPlace handoffSourcePlace;
    private com.social.bookshare.domain.HandoffPlace handoffPlace;

    private Long id;
		private Location location;
		private Book book;
		private String comment;
		private Status status;
        private com.social.bookshare.domain.ShareType shareType;
        private Integer loanPeriodDays;
		private LocalDateTime updatedAt;

	    public Builder handoffSourcePlaceId(Long id) { this.handoffSourcePlaceId=id; return this; }
        public Builder handoffSourcePlace(com.social.bookshare.domain.HandoffPlace place) { this.handoffSourcePlace=place; return this; }
        public Builder handoffPlace(com.social.bookshare.domain.HandoffPlace place) { this.handoffPlace=place; return this; }
        public Builder shareType(com.social.bookshare.domain.ShareType type) { shareType = type; return this; }
        public Builder loanPeriodDays(Integer days) { loanPeriodDays = days; return this; }
        public Builder id(Long id) {
            this.id = id;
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

	    public Builder updatedAt(LocalDateTime updatedAt) {
            this.updatedAt = updatedAt;
            return this;
        }

	    public UserBookResponse build() {
            return new UserBookResponse(this);
        }
	}
}
