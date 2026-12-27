package com.social.bookshare.service;

import java.time.*;
import java.util.*;
import com.social.bookshare.domain.*;
import com.social.bookshare.dto.NotificationMessage;
import com.social.bookshare.repository.*;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.data.domain.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GiveawayService {
    public enum Action { APPROVE, REJECT, CANCEL, DELIVERY, COMPLETION }
    public record View(Long id,Long userBookId,Long giverId,Long receiverId,Long receiverLocationId,
            GiveawayHistory.Status status,Instant requestedAt,Instant approvedAt,Instant deliveredAt,Instant completedAt,
            Instant processedAt,Long processedById,String comment,boolean meetingConfirmed,int meetingRevision,String title) {}
    private final GiveawayHistoryRepository histories;
    private final UserBookRepository books;
    private final UserRepository users;
    private final LocationRepository locations;
    private final NotificationOutboxService outbox;
    private final Clock clock;
    public GiveawayService(GiveawayHistoryRepository histories,UserBookRepository books,UserRepository users,
            LocationRepository locations,NotificationOutboxService outbox,Clock clock) {
        this.histories=histories; this.books=books; this.users=users; this.locations=locations; this.outbox=outbox; this.clock=clock;
    }
    @Transactional
    public View request(Long actorId,Long bookId,Long locationId,String comment) {
        User actor=actor(actorId);
        var book=books.findByIdForUpdate(bookId).orElseThrow(() -> new EntityNotFoundException("Book not found"));
        if(Objects.equals(actorId,book.getOwnerId())) throw new AccessDeniedException("Owner cannot request their own giveaway");
        requireAvailable(book);
        var location=location(actorId,locationId);
        if(histories.existsByUserBookIdAndReceiverIdAndStatus(bookId,actorId,GiveawayHistory.Status.REQUESTED))
            throw new LoanConflictException("A giveaway request is already pending");
        var history=histories.save(GiveawayHistory.request(book,actor,location,comment,clock.instant()));
        notify(actor,history.getGiver(),history,"GIVEAWAY:REQUEST");
        return view(history);
    }
    @Transactional
    public View process(Long actorId,Long id,Action action) {
        User actor=actor(actorId);
        Objects.requireNonNull(action,"Action is required");
        var history=lock(id);
        switch(action) {
            case APPROVE, REJECT, DELIVERY -> {
                requireActor(actorId,history.getGiver().getId());
                requireActor(actorId,history.getUserBook().getOwnerId());
            }
            case COMPLETION -> requireActor(actorId,history.getReceiver().getId());
            case CANCEL -> {
                if(history.getStatus()==GiveawayHistory.Status.REQUESTED) requireActor(actorId,history.getReceiver().getId());
                else if(!Objects.equals(actorId,history.getGiver().getId()) && !Objects.equals(actorId,history.getReceiver().getId()))
                    throw new AccessDeniedException("Only giveaway parties may cancel");
            }
        }
        // Keep the location row locked until ownership transfer commits.
        if(action==Action.APPROVE || action==Action.COMPLETION)
            location(history.getReceiver().getId(),history.getReceiverLocation().getId());
        Instant now=clock.instant();
        try {
        switch(action) {
            case APPROVE -> {
                history.approve(now);
                for(var other:histories.findPendingForUpdate(history.getUserBook().getId())) {
                    other.close(now);
                    notify(actor,other.getReceiver(),other,"GIVEAWAY:CLOSED");
                }
            }
            case REJECT -> history.reject(now);
            case CANCEL -> history.cancel(actor,now);
            case DELIVERY -> { if (!history.getMeeting().isConfirmed()) throw new LoanConflictException("Confirm the meeting place before delivery"); history.deliver(now); }
            case COMPLETION -> history.complete(now);
        }
        } catch(IllegalStateException failure) { throw new LoanConflictException(failure.getMessage()); }
        User receiver=Objects.equals(actorId,history.getGiver().getId())?history.getReceiver():history.getGiver();
        notify(actor,receiver,history,"GIVEAWAY:"+action.name());
        return view(history);
    }
    @Transactional(readOnly=true)
    public View get(Long actorId,Long id) {
        actor(actorId);
        var history=histories.findById(id).orElseThrow(() -> new EntityNotFoundException("Giveaway not found"));
        party(actorId,history);
        return view(history);
    }
    @Transactional(readOnly=true)
    public LoanQueryService.PageResult<View> list(Long actorId,Long bookId,int page,int size) {
        actor(actorId);
        return result(histories.findVisible(actorId,bookId,page(page,size)).map(this::view));
    }
    @Transactional(readOnly=true)
    public LoanQueryService.PageResult<View> giverRequests(Long actorId,Long bookId,int page,int size) {
        actor(actorId);
        var book=books.findById(bookId).orElseThrow(() -> new EntityNotFoundException("Book not found"));
        requireActor(actorId,book.getOwnerId());
        return result(histories.findGiverRequests(actorId,bookId,page(page,size)).map(this::view));
    }
    private GiveawayHistory lock(Long id) {
        Long book=histories.findUserBookId(id).orElseThrow(() -> new EntityNotFoundException("Giveaway not found"));
        books.findByIdForUpdate(book).orElseThrow(() -> new EntityNotFoundException("Book not found"));
        return histories.findByIdForUpdate(id).orElseThrow(() -> new EntityNotFoundException("Giveaway not found"));
    }
    private Location location(Long receiver,Long id) {
        if(id==null) throw new IllegalArgumentException("receiverLocationId is required");
        var location=locations.findByIdForUpdate(id).orElseThrow(() -> new EntityNotFoundException("Location not found"));
        if(!Objects.equals(receiver,location.getUserId())) throw new AccessDeniedException("Location must belong to receiver");
        if(!location.isActive()) throw new LoanConflictException("Receiver location is inactive");
        return location;
    }
    private User actor(Long id) {
        if(id==null) throw new AccessDeniedException("Authentication is required");
        var actor=users.findById(id).orElseThrow(() -> new AccessDeniedException("Unknown user"));
        if(actor.getRole()!=User.Role.USER) throw new AccessDeniedException("User role is required");
        return actor;
    }
    private void requireAvailable(UserBook book) {
        try { book.requireAvailableGiveaway(); }
        catch(IllegalStateException failure) { throw new LoanConflictException(failure.getMessage()); }
    }
    private void requireActor(Long actual,Long expected) {
        if(!Objects.equals(actual,expected)) throw new AccessDeniedException("User is not permitted to perform this action");
    }
    private void party(Long actor,GiveawayHistory history) {
        if(!Objects.equals(actor,history.getGiver().getId()) && !Objects.equals(actor,history.getReceiver().getId()))
            throw new AccessDeniedException("Only giveaway parties may read this history");
    }
    private Pageable page(int page,int size) {
        if(page<0 || size<1 || size>100) throw new IllegalArgumentException("Invalid pagination");
        return PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"id"));
    }
    private <T> LoanQueryService.PageResult<T> result(Page<T> page) {
        return new LoanQueryService.PageResult<>(page.getContent(),page.getNumber(),page.getSize(),page.getTotalElements(),page.getTotalPages());
    }
    private View view(GiveawayHistory h) {
        return new View(h.getId(),h.getUserBook().getId(),h.getGiver().getId(),h.getReceiver().getId(),h.getReceiverLocation().getId(),
                h.getStatus(),h.getRequestedAt(),h.getApprovedAt(),h.getDeliveredAt(),h.getCompletedAt(),h.getProcessedAt(),
                h.getProcessedBy()==null?null:h.getProcessedBy().getId(),h.getComment(),h.getMeeting().isConfirmed(),h.getMeeting().getRevision(),h.getUserBook().getBook().getTitle());
    }
    private void notify(User sender,User receiver,GiveawayHistory h,String type) {
        Map<String,String> content=Map.of("title",h.getUserBook().getBook().getTitle(),"sender",sender.getName(),
                "senderId",sender.getId().toString(),"userBookId",h.getUserBook().getId().toString(),
                "giveawayId",h.getId().toString(),"status",h.getStatus().name());
        outbox.enqueue(NotificationMessage.builder().receiverId(receiver.getId()).type(type).message(h.getComment()).content(content)
                .timestamp(LocalDateTime.ofInstant(clock.instant(),ZoneId.of("Asia/Seoul"))).build());
    }
}
