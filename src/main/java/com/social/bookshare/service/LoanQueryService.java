package com.social.bookshare.service;

import java.time.*;
import java.util.*;
import com.social.bookshare.domain.*;
import com.social.bookshare.repository.*;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class LoanQueryService {
    public record PageResult<T>(List<T> items,int page,int size,long totalElements,int totalPages) {}
    public record ApplicationView(Long id,Long userBookId,Long ownerId,Long applicantId,
            LoanApplication.Status status,Instant requestedAt,Instant expiresAt,Instant processedAt) {}
    public record ContractView(Long id,Long userBookId,Long ownerId,Long borrowerId,
            LoanHistory.LoanStatus status,Integer loanDays,Instant loanDate,Instant dueDate,Instant returnDate,
            int extensionCount,boolean overdue,Instant approvedAt,Instant pickupExpiresAt,boolean meetingConfirmed,int meetingRevision,String title,UserBook.Status bookStatus) {}
    private final LoanApplicationRepository applications;
    private final LoanHistoryRepository contracts;
    private final UserRepository users;
    private final Clock clock;
    public LoanQueryService(LoanApplicationRepository applications,LoanHistoryRepository contracts,UserRepository users,Clock clock) {
        this.applications=applications; this.contracts=contracts; this.users=users; this.clock=clock;
    }
    private void authorize(Long actor) {
        if(actor==null || users.findById(actor).map(User::getRole).orElse(null)!=User.Role.USER)
            throw new AccessDeniedException("Authenticated user is required");
    }
    private Pageable page(int page,int size) {
        if(page<0 || size<1 || size>100) throw new IllegalArgumentException("page must be nonnegative and size between 1 and 100");
        return PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"id"));
    }
    private <T> PageResult<T> result(Page<T> page) {
        return new PageResult<>(page.getContent(),page.getNumber(),page.getSize(),page.getTotalElements(),page.getTotalPages());
    }
    public PageResult<ApplicationView> applications(Long actor,Long book,int page,int size) {
        authorize(actor);
        Instant now=clock.instant();
        return result(applications.findVisible(actor,book,page(page,size)).map(a -> application(a,now)));
    }
    public ApplicationView application(Long actor,Long id) {
        authorize(actor);
        var item=applications.findById(id).orElseThrow(() -> new EntityNotFoundException("Application not found"));
        party(actor,item.getOwner().getId(),item.getApplicant().getId());
        return application(item,clock.instant());
    }
    private ApplicationView application(LoanApplication a,Instant now) {
        var status=a.getStatus();
        if(status==LoanApplication.Status.REQUESTED && !now.isBefore(a.getExpiresAt())) status=LoanApplication.Status.EXPIRED;
        return new ApplicationView(a.getId(),a.getUserBook().getId(),a.getOwner().getId(),a.getApplicant().getId(),
                status,a.getRequestedAt(),a.getExpiresAt(),a.getProcessedAt());
    }
    public PageResult<ContractView> contracts(Long actor,Long book,int page,int size) {
        authorize(actor);
        Clock instant=Clock.fixed(clock.instant(),ZoneOffset.UTC);
        return result(contracts.findVisible(actor,book,page(page,size)).map(h -> contract(h,instant)));
    }
    public ContractView contract(Long actor,Long id) {
        authorize(actor);
        var item=contracts.findById(id).orElseThrow(() -> new EntityNotFoundException("Contract not found"));
        party(actor,item.getOwner().getId(),item.getLoaner().getId());
        return contract(item,clock);
    }
    private ContractView contract(LoanHistory h,Clock time) {
        return new ContractView(h.getId(),h.getUserBook().getId(),h.getOwner().getId(),h.getLoaner().getId(),
                h.isPickupExpired(time.instant())?LoanHistory.LoanStatus.EXPIRED:h.getLoanStatus(),h.getLoanDays(),h.getLoanDate(),h.getDueDate(),h.getReturnDate(),
                h.getExtensionCount(),h.isOverdue(time),h.getApprovedAt(),h.getPickupExpiresAt(),h.getMeeting().isConfirmed(),h.getMeeting().getRevision(),h.getUserBook().getBook().getTitle(),h.getUserBook().getStatus());
    }
    private void party(Long actor,Long owner,Long borrower) {
        if(!Objects.equals(actor,owner) && !Objects.equals(actor,borrower)) throw new AccessDeniedException("Only transaction parties may read this record");
    }
}
