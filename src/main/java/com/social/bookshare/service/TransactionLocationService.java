package com.social.bookshare.service;

import java.time.*;
import java.util.*;
import com.social.bookshare.domain.*;
import com.social.bookshare.dto.NotificationMessage;
import com.social.bookshare.repository.*;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(noRollbackFor=LoanConflictException.class)
public class TransactionLocationService {
    public record View(Long userBookId,Long ownerId,Long locationId,String label,String address,Double lon,Double lat,int revision,Instant proposedAt,Instant confirmedAt,boolean confirmed) {}
    private final LoanHistoryRepository loans;
    private final GiveawayHistoryRepository giveaways;
    private final UserBookRepository books;
    private final UserRepository users;
    private final Clock clock;
    private final NotificationOutboxService outbox;
    private final SavedPlaceService savedPlaces;
    public TransactionLocationService(LoanHistoryRepository loans,GiveawayHistoryRepository giveaways,UserBookRepository books,UserRepository users,Clock clock,NotificationOutboxService outbox,SavedPlaceService savedPlaces) {
        this.savedPlaces=savedPlaces;
        this.loans=loans; this.giveaways=giveaways; this.books=books; this.users=users; this.clock=clock; this.outbox=outbox;
    }
    public View loan(Long actor,Long id) { var item=loanRecord(actor,id); return view(item.getUserBook(),item.getMeeting()); }
    public View giveaway(Long actor,Long id) { var item=giveawayRecord(actor,id); return view(item.getUserBook(),item.getMeeting()); }
    public View proposeLoan(Long actor,Long id,String label,String address,Double lat,Double lon) {
        var item=loanRecord(actor,id); owner(actor,item.getOwner().getId());
        item.getMeeting().propose(label,address,lat,lon,clock.instant());
        savedPlaces.remember(actor,HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,label,address,lat,lon,null));
        notify(actor,item.getLoaner().getId(),item.getUserBook(),"MEETING:PROPOSE");
        return view(item.getUserBook(),item.getMeeting());
    }
    public View proposeGiveaway(Long actor,Long id,String label,String address,Double lat,Double lon) {
        var item=giveawayRecord(actor,id); owner(actor,item.getGiver().getId());
        if(item.getStatus()!=GiveawayHistory.Status.APPROVED) throw new LoanConflictException("Delivery already started");
        item.getMeeting().propose(label,address,lat,lon,clock.instant());
        savedPlaces.remember(actor,HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,label,address,lat,lon,null));
        notify(actor,item.getReceiver().getId(),item.getUserBook(),"MEETING:PROPOSE");
        return view(item.getUserBook(),item.getMeeting());
    }
    public View confirmLoan(Long actor,Long id,int revision) {
        var item=loanRecord(actor,id); owner(actor,item.getLoaner().getId());
        confirm(item.getMeeting(),revision); notify(actor,item.getOwner().getId(),item.getUserBook(),"MEETING:CONFIRM");
        return view(item.getUserBook(),item.getMeeting());
    }
    public View confirmGiveaway(Long actor,Long id,int revision) {
        var item=giveawayRecord(actor,id); owner(actor,item.getReceiver().getId());
        if(item.getStatus()!=GiveawayHistory.Status.APPROVED) throw new LoanConflictException("Delivery already started");
        confirm(item.getMeeting(),revision); notify(actor,item.getGiver().getId(),item.getUserBook(),"MEETING:CONFIRM");
        return view(item.getUserBook(),item.getMeeting());
    }
    public void cancelLoan(Long actor,Long id) {
        var item=loanRecord(actor,id);
        if(item.getLoanStatus()!=LoanHistory.LoanStatus.APPROVED) throw new LoanConflictException("Pickup already completed");
        item.cancelBeforePickup();
        notify(actor,Objects.equals(actor,item.getOwner().getId())?item.getLoaner().getId():item.getOwner().getId(),item.getUserBook(),"LOAN:CANCEL_APPROVED");
    }
    private LoanHistory loanRecord(Long actor,Long id) {
        actor(actor); lockBook(loans.findUserBookId(id).orElseThrow(() -> new EntityNotFoundException("Contract not found")));
        var item=loans.findByIdForUpdate(id).orElseThrow(() -> new EntityNotFoundException("Contract not found"));
        party(actor,item.getOwner().getId(),item.getLoaner().getId());
        var book=item.getUserBook();
        if(item.isPickupExpired(clock.instant())) throw denied();
        boolean active=switch(item.getLoanStatus()) {
            case APPROVED -> book.getStatus()==UserBook.Status.PENDING_LOAN && item.getPickupExpiresAt()!=null;
            case LOANED -> book.getStatus()==UserBook.Status.LOANED || book.getStatus()==UserBook.Status.PENDING_RETURN;
            default -> false;
        };
        if(!active || !Objects.equals(book.getOwnerId(),item.getOwner().getId())) throw denied();
        return item;
    }
    private GiveawayHistory giveawayRecord(Long actor,Long id) {
        actor(actor); lockBook(giveaways.findUserBookId(id).orElseThrow(() -> new EntityNotFoundException("Giveaway not found")));
        var item=giveaways.findByIdForUpdate(id).orElseThrow(() -> new EntityNotFoundException("Giveaway not found"));
        party(actor,item.getGiver().getId(),item.getReceiver().getId());
        var book=item.getUserBook();
        if((item.getStatus()!=GiveawayHistory.Status.APPROVED && item.getStatus()!=GiveawayHistory.Status.DELIVERED)
            || book.getStatus()!=UserBook.Status.PENDING_GIVEAWAY || !Objects.equals(book.getOwnerId(),item.getGiver().getId())) throw denied();
        return item;
    }
    private void confirm(MeetingAgreement meeting,int revision) { try { meeting.confirm(revision,clock.instant()); } catch(IllegalStateException error) { throw new LoanConflictException("Meeting proposal changed; refresh before confirming"); } }
    private void actor(Long id) { if(id==null || users.findById(id).map(User::getRole).orElse(null)!=User.Role.USER) throw denied(); }
    private void lockBook(Long id) { books.findByIdForUpdate(id).orElseThrow(() -> new EntityNotFoundException("Book not found")); }
    private void party(Long actor,Long first,Long second) { if(!Objects.equals(actor,first) && !Objects.equals(actor,second)) throw denied(); }
    private void owner(Long actor,Long expected) { if(!Objects.equals(actor,expected)) throw denied(); }
    private View view(UserBook book,MeetingAgreement meeting) {
        return new View(book.getId(),book.getOwnerId(),null,meeting.getLabel(),meeting.getAddress(),meeting.getLon(),meeting.getLat(),meeting.getRevision(),meeting.getProposedAt(),meeting.getConfirmedAt(),meeting.isConfirmed());
    }
    private void notify(Long actor,Long receiver,UserBook book,String type) {
        outbox.enqueue(NotificationMessage.builder().receiverId(receiver).type(type).content(Map.of("userBookId",book.getId().toString(),"senderId",actor.toString()))
            .timestamp(LocalDateTime.ofInstant(clock.instant(),ZoneId.of("Asia/Seoul"))).build());
    }
    private AccessDeniedException denied() { return new AccessDeniedException("Meeting is unavailable for this actor or transaction state"); }
}
