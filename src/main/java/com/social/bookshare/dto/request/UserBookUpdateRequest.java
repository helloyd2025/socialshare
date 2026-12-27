package com.social.bookshare.dto.request;

public class UserBookUpdateRequest {
    @jakarta.validation.Valid private HandoffPlaceRequest handoffPlace;
    public HandoffPlaceRequest getHandoffPlace() { return handoffPlace; }
    public void setHandoffPlace(HandoffPlaceRequest place) { handoffPlace=place; }

	private Long id;
	
	// user_locations
	private Long locationId;
	private double userLat;
	private double userLon;
	private String address;
	
	// user_books
	private String comment;
	private String status;
    @jakarta.validation.constraints.NotNull
    private com.social.bookshare.domain.ShareType shareType;
    private Integer loanPeriodDays;
    public com.social.bookshare.domain.ShareType getShareType() { return shareType; }
    public Integer getLoanPeriodDays() { return loanPeriodDays; }
    public void setShareType(com.social.bookshare.domain.ShareType type) { shareType = type; }
    public void setLoanPeriodDays(Integer days) { loanPeriodDays = days; }
	
    @com.fasterxml.jackson.annotation.JsonIgnore
    @jakarta.validation.constraints.AssertTrue(message = "Invalid shareType and loanPeriodDays combination")
    public boolean isSharingPolicyValid() {
        try { new com.social.bookshare.domain.SharingPolicy(shareType, loanPeriodDays); return true; }
        catch (IllegalArgumentException error) { return false; }
    }
	// Getters
	public Long getId() { return id; }
	public Long getLocationId() { return locationId; }
	public double getUserLat() { return userLat; }
	public double getUserLon() { return userLon; }
	public String getAddress() { return address; }
	public String getComment() { return comment; }
	public String getStatus() { return status; }
	
	// Setters
	public void setLocationId(Long locationId) { this.locationId = locationId; }
}
