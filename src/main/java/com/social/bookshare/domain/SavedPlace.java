package com.social.bookshare.domain;

import jakarta.persistence.*;

/** Private reusable location snapshot; never exposed by public searches. */
@Entity
@Table(name="saved_places")
public class SavedPlace {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="user_id",nullable=false) private User user;
    @Embedded private HandoffPlace place;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="storage_location_id",unique=true) private Location storage;
    @Column(name="is_active",nullable=false) private boolean active=true;
    protected SavedPlace() {}
    public SavedPlace(User user,HandoffPlace place) { this.user=user; this.place=place; }
    public Long getId() { return id; }
    public Long getUserId() { return user.getId(); }
    public HandoffPlace getPlace() { return place; }
    public void update(HandoffPlace value) { place=value; }
    public Location getStorage() { return storage; }
    public void bindStorage(Location value) { storage=value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active=value; }
}
