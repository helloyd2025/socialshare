package com.social.bookshare.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.social.bookshare.dto.response.BookSearchResult;

public class BookRegisterRequest {
    @jakarta.validation.Valid private HandoffPlaceRequest handoffPlace;
    public HandoffPlaceRequest getHandoffPlace() { return handoffPlace; }
    public void setHandoffPlace(HandoffPlaceRequest place) { handoffPlace=place; }
	
    @com.fasterxml.jackson.annotation.JsonCreator
	public BookRegisterRequest() {}
	
    @com.fasterxml.jackson.annotation.JsonCreator(mode = com.fasterxml.jackson.annotation.JsonCreator.Mode.DISABLED)
	public BookRegisterRequest(
			String isbn13, String title, short volume, String className, String author, String publisher, String imageUrl, String comment,
			double userLat, double userLon, String label, String address, String status) {
		this.isbn13 = isbn13;
		this.title = title;
		this.volume = volume;
		this.className = className;
		this.author = author;
		this.publisher = publisher;
		this.imageUrl = imageUrl;
		this.comment = comment;
		this.userLat = userLat;
		this.userLon = userLon;
		this.label = label;
		this.address = address;
		this.status = status;
	}

	// book
	private String isbn13;
	private String title;
	private Short volume;
	
	@JsonProperty("class_nm")
	private String className;
	
	private String author;
	private String publisher;
	private String imageUrl;
	private String comment;
	
	// location
	private Double userLat;
	private Double userLon;
	private String label;
	private String address;
	
	// user
	private String status;
    @jakarta.validation.constraints.NotNull
    private com.social.bookshare.domain.ShareType shareType;
    private Integer loanPeriodDays;
    public com.social.bookshare.domain.ShareType getShareType() { return shareType; }
    public Integer getLoanPeriodDays() { return loanPeriodDays; }
    public void setShareType(com.social.bookshare.domain.ShareType type) { shareType = type; }
    public void setLoanPeriodDays(Integer days) { loanPeriodDays = days; }
	
	// server side set
	private Long bookId;
	private Long locationId;
    @JsonProperty("firstBook")
	private Boolean isFirstBook;
	
    @com.fasterxml.jackson.annotation.JsonIgnore
	public boolean isEitherOr() { // must include only one
		return (title == null) ^ (isbn13 == null);
	}
	
	public void setBookSearchResult(BookSearchResult bookResult) {
		this.isbn13 = bookResult.getIsbn13();
		this.title = bookResult.getTitle();
		this.volume = bookResult.getVolume();
		this.className = String.valueOf(bookResult.getClassName());
		this.author = bookResult.getAuthor();
		this.publisher = bookResult.getPublisher();
		this.imageUrl = bookResult.getImage();
		this.isFirstBook = bookResult.fromLibrary(); // This is required for searching DB before API here
	}
	
    @com.fasterxml.jackson.annotation.JsonIgnore
    @jakarta.validation.constraints.AssertTrue(message = "Invalid shareType and loanPeriodDays combination")
    public boolean isSharingPolicyValid() {
        try { new com.social.bookshare.domain.SharingPolicy(shareType, loanPeriodDays); return true; }
        catch (IllegalArgumentException error) { return false; }
    }
	// Getters
	public Long getBookId() { return bookId; }
	public String getTitle() { return title; }
	public Short getVolume() { return volume; }
	public String getClassName() { return className; }
	public String getAuthor() { return author; }
	public String getPublisher() { return publisher; }
	public String getIsbn13() { return isbn13; }
	public String getImageUrl() { return imageUrl; }
	public String getComment() { return comment; }
	public Long getLocationId() { return locationId; }
	public Double getUserLat() { return userLat; }
	public Double getUserLon() { return userLon; }
	public String getLabel() { return label; }
	public String getAddress() { return address; }
	public String getStatus() { return status; }
	public Boolean isFirstBook() { return isFirstBook; }
	
	// Setters
	public void setIsbn13(String isbn13) { this.isbn13 = isbn13; } // to set fake ISBN for independent books
	public void setBookId(Long bookId) { this.bookId = bookId; }
	public void setLocationId(Long locationId) { this.locationId = locationId; }
    public void setUserLat(Double latitude) { this.userLat = latitude; }
    public void setUserLon(Double longitude) { this.userLon = longitude; }
    public void setLabel(String label) { this.label = label; }
    public void setAddress(String address) { this.address = address; }
    public void setTitle(String title) { this.title = title; }
    public void setVolume(Short volume) { this.volume = volume; }
    @JsonProperty("class_nm")
    public void setClassName(String className) { this.className = className; }
    public void setAuthor(String author) { this.author = author; }
    public void setPublisher(String publisher) { this.publisher = publisher; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public void setComment(String comment) { this.comment = comment; }
    public void setStatus(String status) { this.status = status; }
}
