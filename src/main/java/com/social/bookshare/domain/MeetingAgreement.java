package com.social.bookshare.domain;

import java.time.Instant;
import jakarta.persistence.*;

/** Exact venue shared explicitly for one transaction; unrelated to storage. */
@Embeddable
public class MeetingAgreement {
    @Column(name="meeting_label",length=120) private String label;
    @Column(name="meeting_address",length=500) private String address;
    @Column(name="meeting_lat") private Double lat;
    @Column(name="meeting_lon") private Double lon;
    @Column(name="meeting_proposed_at") private Instant proposedAt;
    @Column(name="meeting_confirmed_at") private Instant confirmedAt;
    @Column(name="meeting_revision",nullable=false) private int revision;
    public void propose(String label,String address,Double lat,Double lon,Instant now) {
        HandoffPlace.validatePoint(lat,lon);
        if(label==null || label.isBlank() || label.length()>120 || address==null || address.isBlank() || address.length()>500) throw new IllegalArgumentException("Meeting label and address are required");
        if(proposedAt!=null && now.isBefore(proposedAt)) throw new IllegalStateException("Proposal cannot precede previous proposal");
        this.label=label.strip(); this.address=address.strip(); this.lat=lat; this.lon=lon; proposedAt=now; confirmedAt=null; revision++;
    }
    public void confirm(int expectedRevision,Instant now) {
        if(revision==0 || revision!=expectedRevision || confirmedAt!=null || now.isBefore(proposedAt)) throw new IllegalStateException("Meeting proposal changed or is already confirmed");
        confirmedAt=now;
    }
    public boolean isConfirmed() { return confirmedAt!=null; }
    public String getLabel() { return label; }
    public String getAddress() { return address; }
    public Double getLat() { return lat; }
    public Double getLon() { return lon; }
    public Instant getProposedAt() { return proposedAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public int getRevision() { return revision; }
}
