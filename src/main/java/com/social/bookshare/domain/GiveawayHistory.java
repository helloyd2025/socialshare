package com.social.bookshare.domain;

import java.time.Instant;
import java.util.Objects;
import jakarta.persistence.*;

@Entity
@Table(name="giveaway_histories")
public class GiveawayHistory {
    @jakarta.persistence.Embedded private MeetingAgreement meeting = new MeetingAgreement();
    public MeetingAgreement getMeeting() { if(meeting==null) meeting=new MeetingAgreement(); return meeting; }
    public enum Status { REQUESTED, APPROVED, REJECTED, CANCELED, CLOSED, DELIVERED, COMPLETED }
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="user_book_id",nullable=false) private UserBook userBook;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="giver_id",nullable=false) private User giver;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="receiver_id",nullable=false) private User receiver;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="receiver_location_id",nullable=false) private Location receiverLocation;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private Status status;
    @Column(nullable=false) private Instant requestedAt;
    private Instant approvedAt;
    private Instant deliveredAt;
    private Instant completedAt;
    private Instant processedAt;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="processed_by_id") private User processedBy;
    @Column(length=1000) private String comment;
    @Version private long version;
    protected GiveawayHistory() {}

    public static GiveawayHistory request(UserBook book,User receiver,Location location,String comment,Instant now) {
        book.requireAvailableGiveaway();
        if(receiver==null || receiver.getId()==null || Objects.equals(book.getOwnerId(),receiver.getId()))
            throw new IllegalStateException("Owner cannot request their own giveaway");
        requireLocation(receiver,location);
        if(comment!=null && comment.length()>1000) throw new IllegalArgumentException("Comment must be at most 1000 characters");
        var history=new GiveawayHistory();
        history.userBook=book; history.giver=book.getOwner(); history.receiver=receiver; history.receiverLocation=location;
        history.comment=comment; history.requestedAt=Objects.requireNonNull(now); history.status=Status.REQUESTED;
        return history;
    }
    public static void requireLocation(User receiver,Location location) {
        if(location==null || !location.isActive() || !Objects.equals(receiver.getId(),location.getUserId()))
            throw new IllegalStateException("Receiver location must be active and owned by receiver");
    }
    public void approve(Instant now) {
        require(Status.REQUESTED,now); requireCurrentGiver(); requireLocation(receiver,receiverLocation);
        userBook.approveGiveaway(); status=Status.APPROVED; approvedAt=now;
    }
    public void reject(Instant now) {
        require(Status.REQUESTED,now); requireCurrentGiver(); finish(Status.REJECTED,giver,now);
    }
    public void close(Instant now) {
        require(Status.REQUESTED,now); requireCurrentGiver(); finish(Status.CLOSED,giver,now);
    }
    public void cancel(User actor,Instant now) {
        requireTime(now);
        if(status==Status.REQUESTED) {
            if(!Objects.equals(actor.getId(),receiver.getId())) throw new IllegalStateException("Only applicant may cancel a pending request");
        } else if(status==Status.APPROVED) {
            requireCurrentGiver();
            if(!Objects.equals(actor.getId(),giver.getId()) && !Objects.equals(actor.getId(),receiver.getId()))
                throw new IllegalStateException("Only giveaway parties may cancel");
            userBook.cancelGiveaway();
        } else throw new IllegalStateException("Giveaway cannot be canceled in its current state");
        finish(Status.CANCELED,actor,now);
    }
    public void deliver(Instant now) {
        require(Status.APPROVED,now); requireCurrentGiver(); requirePendingBook();
        deliveredAt=now; status=Status.DELIVERED;
    }
    public void complete(Instant now) {
        require(Status.DELIVERED,now); requireCurrentGiver();
        userBook.transferOwnership(giver,receiver,receiverLocation);
        completedAt=now; finish(Status.COMPLETED,receiver,now);
    }
    public void requireCurrentGiver() {
        if(!Objects.equals(giver.getId(),userBook.getOwnerId())) throw new IllegalStateException("Giver no longer owns this book");
    }
    private void requirePendingBook() {
        if(userBook.getShareType()!=ShareType.GIVEAWAY || userBook.getStatus()!=UserBook.Status.PENDING_GIVEAWAY)
            throw new IllegalStateException("Book has no active giveaway");
    }
    private void require(Status expected,Instant now) {
        if(status!=expected) throw new IllegalStateException("Giveaway cannot be processed in its current state");
        requireTime(now);
    }
    private void requireTime(Instant now) {
        Instant latest=deliveredAt!=null?deliveredAt:approvedAt!=null?approvedAt:requestedAt;
        if(now.isBefore(latest)) throw new IllegalStateException("Processing cannot precede previous transition");
    }
    private void finish(Status next,User actor,Instant now) { status=next; processedAt=now; processedBy=actor; }
    public Long getId() { return id; }
    public UserBook getUserBook() { return userBook; }
    public User getGiver() { return giver; }
    public User getReceiver() { return receiver; }
    public Location getReceiverLocation() { return receiverLocation; }
    public Status getStatus() { return status; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getApprovedAt() { return approvedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getProcessedAt() { return processedAt; }
    public User getProcessedBy() { return processedBy; }
    public String getComment() { return comment; }
}
