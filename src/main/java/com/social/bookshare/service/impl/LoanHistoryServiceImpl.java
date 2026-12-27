package com.social.bookshare.service.impl;

import java.time.*;
import java.util.*;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.social.bookshare.domain.*;
import com.social.bookshare.domain.LoanHistory.LoanStatus;
import com.social.bookshare.dto.NotificationMessage;
import com.social.bookshare.repository.*;
import com.social.bookshare.service.*;
import jakarta.persistence.EntityNotFoundException;

@Service
public class LoanHistoryServiceImpl implements LoanHistoryService {
    public enum LoanAction {
        REQUEST_LOAN, APPROVE_LOAN, CANCEL_LOAN, REJECT_LOAN, CONFIRM_LOAN, VOID_LOAN,
        REQUEST_RETURN, CANCEL_RETURN, CONFIRM_RETURN
    }
    private final LoanHistoryRepository histories;
    private final LoanApplicationRepository applications;
    private final UserBookRepository books;
    private final UserRepository users;
    private final Clock clock;
    private final NotificationOutboxService outbox;
    private final LoanPickupExpiryService pickupExpiry;
    public LoanHistoryServiceImpl(LoanHistoryRepository histories, LoanApplicationRepository applications,
            UserBookRepository books, UserRepository users, Clock clock, NotificationOutboxService outbox,LoanPickupExpiryService pickupExpiry) {
        this.histories=histories; this.applications=applications; this.books=books;
        this.users=users; this.clock=clock; this.outbox=outbox; this.pickupExpiry=pickupExpiry;
    }

    // 상태 충돌 응답에서도 이 호출의 만료 정리는 커밋한다.
    @Override
    @Transactional(noRollbackFor=LoanConflictException.class)
    public void processAction(Long bookId, Long actorId, Long targetId, LoanAction action, String comment) {
        if (actorId==null) throw new AccessDeniedException("Authentication is required");
        Objects.requireNonNull(action, "Action is required");
        User actor=users.findById(actorId).orElseThrow(() -> new AccessDeniedException("Unknown user"));
        if (actor.getRole()!=User.Role.USER) throw new AccessDeniedException("User role is required");
        UserBook book=books.findByIdForUpdate(bookId).orElseThrow(() -> new EntityNotFoundException("Book not found"));
        boolean ownerAction=switch(action) {
            case APPROVE_LOAN, REJECT_LOAN, VOID_LOAN, CONFIRM_RETURN -> true;
            default -> false;
        };
        if (ownerAction) {
            requireActor(actorId, book.getOwnerId());
        } else {
            // A giveaway receiver may still cancel their own application submitted to the former owner.
            if (Objects.equals(actorId, book.getOwnerId()) && action!=LoanAction.CANCEL_LOAN)
                throw new AccessDeniedException("Owner cannot act as borrower");
            if (targetId!=null) requireActor(actorId, targetId);
            targetId=actorId;
        }
        if(action==LoanAction.CONFIRM_LOAN) {
            var approved=histories.findApprovedForUpdate(bookId).orElse(null);
            if(approved!=null) requireActor(actorId,approved.getLoaner().getId());
        }
        boolean pickupExpired=pickupExpiry.expireBook(bookId);
        if(pickupExpired && action==LoanAction.CONFIRM_LOAN) throw new LoanPickupExpiredException();
        Instant now=clock.instant();
        List<LoanApplication> pending=applications.findPendingForUpdate(bookId);
        for (var application:pending) application.expire(now);
        // 만료 행의 UPDATE를 먼저 반영해 재신청 INSERT와 부분 유니크 인덱스가 충돌하지 않게 한다.
        applications.flush();
        switch(action) {
            case REQUEST_LOAN -> {
                requireAvailableRent(book);
                if (pending.stream().anyMatch(a -> a.getStatus()==LoanApplication.Status.REQUESTED && a.getApplicant().getId().equals(actorId)))
                    throw conflict("Duplicate pending application");
                applications.save(LoanApplication.request(book,actor,now));
                notify(actor,book.getOwner(),"LOAN:REQUEST",comment,book,book.getLoanPeriodDays());
            }
            case APPROVE_LOAN -> {
                requireAvailableRent(book);
                var selected=pendingApplication(pending,targetId);
                requireActor(actorId,selected.getOwner().getId());
                book.approveLoan();
                selected.approve(now);
                histories.save(LoanHistory.builder().userBook(book).loaner(selected.getApplicant()).approvedAt(now).build());
                for (var application:pending) {
                    if (application.getStatus()==LoanApplication.Status.REQUESTED && Objects.equals(application.getOwner().getId(),actorId)) {
                        application.reject(now);
                        histories.save(LoanHistory.builder().userBook(book).loaner(application.getApplicant())
                                .loanStatus(LoanStatus.PREOCCUPIED).build());
                        notify(actor,application.getApplicant(),"LOAN:REJECT",null,book,null);
                    }
                }
                notify(actor,selected.getApplicant(),"LOAN:APPROVE",comment,book,null);
            }
            case CANCEL_LOAN, REJECT_LOAN -> {
                var selected=pendingApplication(pending,targetId);
                if (action==LoanAction.REJECT_LOAN) requireActor(actorId,selected.getOwner().getId());
                if (action==LoanAction.CANCEL_LOAN) selected.cancel(now); else selected.reject(now);
                histories.save(LoanHistory.builder().userBook(book).loaner(selected.getApplicant())
                        .owner(selected.getOwner())
                        .loanStatus(action==LoanAction.CANCEL_LOAN?LoanStatus.CANCELED:LoanStatus.REJECTED).build());
                notify(actor,action==LoanAction.CANCEL_LOAN?selected.getOwner():selected.getApplicant(),
                        action==LoanAction.CANCEL_LOAN?"LOAN:CANCEL":"LOAN:REJECT",comment,book,null);
            }
            case CONFIRM_LOAN -> {
                if (book.getStatus()!=UserBook.Status.PENDING_LOAN) throw conflict("Book is not awaiting loan confirmation");
                var history=histories.findLoanHistoryApproved(bookId,actorId)
                        .orElseThrow(() -> new AccessDeniedException("Only the approved borrower may confirm"));
                if (!history.getMeeting().isConfirmed()) throw conflict("Confirm the meeting place before pickup");
                book.confirmLoan(); history.confirmLoan(clock);
                notify(actor,book.getOwner(),"LOAN:CONFIRM",comment,book,history.getLoanDays());
            }
            case VOID_LOAN -> {
                if (book.getStatus()!=UserBook.Status.PENDING_LOAN) throw conflict("Book is not awaiting loan confirmation");
                User occupant=histories.findCurrentOccupant(bookId).orElseThrow(() -> conflict("No current contract"));
                if (targetId!=null) requireActor(targetId,occupant.getId());
                var history=histories.findLoanHistoryApproved(bookId,occupant.getId()).orElseThrow(() -> conflict("No approved contract"));
                book.voidLoan(); history.voidLoan();
                notify(actor,occupant,"LOAN:VOID",comment,book,null);
            }
            case REQUEST_RETURN, CANCEL_RETURN, CONFIRM_RETURN -> {
                User occupant=histories.findCurrentOccupant(bookId).orElseThrow(() -> conflict("No current contract"));
                if (targetId!=null) requireActor(targetId,occupant.getId());
                if (action!=LoanAction.CONFIRM_RETURN) requireActor(actorId,occupant.getId());
                var history=histories.findCurrentLoan(bookId,occupant.getId()).orElseThrow(() -> conflict("No active loan"));
                if (action==LoanAction.REQUEST_RETURN) {
                    if (book.getStatus()!=UserBook.Status.LOANED) throw conflict("Book is not on loan");
                    book.requestReturn();
                } else if (action==LoanAction.CANCEL_RETURN) {
                    if (book.getStatus()!=UserBook.Status.PENDING_RETURN) throw conflict("Book has no pending return");
                    book.cancelReturnRequest();
                } else {
                    if (book.getStatus()!=UserBook.Status.PENDING_RETURN) throw conflict("Book has no pending return");
                    history.confirmReturn(clock); book.confirmReturn();
                }
                String type=switch(action) {
                    case REQUEST_RETURN -> "RETURN:REQUEST";
                    case CANCEL_RETURN -> "RETURN:REQUEST:CANCEL";
                    default -> "RETURN:CONFIRM";
                };
                notify(actor,action==LoanAction.CONFIRM_RETURN?occupant:book.getOwner(),type,comment,book,null);
            }
        }
    }
    private void requireAvailableRent(UserBook book) {
        if (book.getShareType()!=ShareType.RENT || book.getStatus()!=UserBook.Status.AVAILABLE)
            throw conflict("Book is not available for rent");
    }
    private LoanApplication pendingApplication(List<LoanApplication> pending, Long targetId) {
        if (targetId==null) throw new IllegalArgumentException("loaner_id is required to select an application");
        return pending.stream().filter(a -> a.getStatus()==LoanApplication.Status.REQUESTED && a.getApplicant().getId().equals(targetId))
                .findFirst().orElseThrow(() -> conflict("Application is absent, processed or expired"));
    }
    private void requireActor(Long actual,Long expected) {
        if (!Objects.equals(actual,expected)) throw new AccessDeniedException("User is not permitted to perform this action");
    }
    private LoanConflictException conflict(String message) { return new LoanConflictException(message); }
    private void notify(User sender,User receiver,String type,String comment,UserBook book,Integer days) {
        Map<String,String> content=new HashMap<>();
        content.put("title",book.getBook().getTitle()); content.put("sender",sender.getName());
        content.put("senderId",sender.getId().toString());
        content.put("userBookId",book.getId().toString());
        if (days!=null) content.put("days",days.toString());
        var message=NotificationMessage.builder().receiverId(receiver.getId()).type(type).message(comment)
                .content(content).timestamp(LocalDateTime.ofInstant(clock.instant(),ZoneId.of("Asia/Seoul"))).build();
        outbox.enqueue(message);
    }
}
