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
public class LoanExtensionService {
    public enum Action { APPROVE, REJECT, CANCEL }
    public record View(Long id,Long loanHistoryId,int requestedDays,LoanExtension.Status status,
            Instant requestedAt,Instant processedAt,String comment) {}
    public static class Conflict extends LoanConflictException {
        private final String code;
        public Conflict(String code,String message) { super(message); this.code=code; }
        public String getCode() { return code; }
    }
    private final LoanHistoryRepository contracts;
    private final UserBookRepository books;
    private final UserRepository users;
    private final LoanExtensionRepository extensions;
    private final NotificationOutboxService outbox;
    private final Clock clock;
    public LoanExtensionService(LoanHistoryRepository contracts,UserBookRepository books,UserRepository users,
            LoanExtensionRepository extensions,NotificationOutboxService outbox,Clock clock) {
        this.contracts=contracts; this.books=books; this.users=users;
        this.extensions=extensions; this.outbox=outbox; this.clock=clock;
    }
    @Transactional
    public View request(Long actorId,Long contractId,int days,String comment) {
        User actor=actor(actorId);
        LoanHistory contract=lock(contractId);
        requireActor(actorId,contract.getLoaner().getId());
        Instant now=clock.instant();
        LoanExtension.validateDays(days);
        if(contract.getDueDate()!=null && !now.isBefore(contract.getDueDate()))
            throw new Conflict("LOAN_EXTENSION_DEADLINE_PASSED","반납 예정일 당일부터는 연장 신청할 수 없습니다.");
        if(extensions.existsByLoanHistoryIdAndStatus(contractId,LoanExtension.Status.REQUESTED))
            throw new Conflict("LOAN_EXTENSION_PENDING","An extension request is already pending");
        LoanExtension extension;
        try { extension=LoanExtension.request(contract,days,comment,now); }
        catch(IllegalStateException failure) { throw conflict(failure); }
        extensions.save(extension);
        notify(actor,contract.getUserBook().getOwner(),extension,"EXTENSION:REQUEST");
        return view(extension);
    }
    @Transactional
    public View process(Long actorId,Long contractId,Long extensionId,Action action) {
        User actor=actor(actorId);
        Objects.requireNonNull(action,"Action is required");
        LoanHistory contract=lock(contractId);
        requireActor(actorId,action==Action.CANCEL?contract.getLoaner().getId():contract.getUserBook().getOwnerId());
        var extension=extensions.findForUpdate(extensionId,contractId)
                .orElseThrow(() -> new EntityNotFoundException("Extension not found for this contract"));
        Instant now=clock.instant();
        try {
            switch(action) {
                case APPROVE -> extension.approve(now);
                case REJECT -> extension.reject(now);
                case CANCEL -> extension.cancel(now);
            }
        } catch(IllegalStateException failure) { throw conflict(failure); }
        notify(actor,action==Action.CANCEL?contract.getUserBook().getOwner():contract.getLoaner(),
                extension,"EXTENSION:"+action.name());
        return view(extension);
    }
    @Transactional(readOnly=true)
    public LoanQueryService.PageResult<View> list(Long actorId,Long contractId,int page,int size) {
        actor(actorId);
        if(page<0 || size<1 || size>100) throw new IllegalArgumentException("Invalid pagination");
        var contract=contracts.findById(contractId).orElseThrow(() -> new EntityNotFoundException("Contract not found"));
        if(!Objects.equals(actorId,contract.getOwner().getId()) && !Objects.equals(actorId,contract.getLoaner().getId()))
            throw new AccessDeniedException("Only transaction parties may read extensions");
        var result=extensions.findByLoanHistoryId(contractId,PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"id"))).map(this::view);
        return new LoanQueryService.PageResult<>(result.getContent(),page,size,result.getTotalElements(),result.getTotalPages());
    }
    private LoanHistory lock(Long id) {
        Long bookId=contracts.findUserBookId(id).orElseThrow(() -> new EntityNotFoundException("Contract not found"));
        books.findByIdForUpdate(bookId).orElseThrow(() -> new EntityNotFoundException("Book not found"));
        return contracts.findByIdForUpdate(id).orElseThrow(() -> new EntityNotFoundException("Contract not found"));
    }
    private User actor(Long id) {
        if(id==null) throw new AccessDeniedException("Authentication is required");
        var user=users.findById(id).orElseThrow(() -> new AccessDeniedException("Unknown user"));
        if(user.getRole()!=User.Role.USER) throw new AccessDeniedException("User role is required");
        return user;
    }
    private void requireActor(Long actual,Long expected) {
        if(!Objects.equals(actual,expected)) throw new AccessDeniedException("User is not permitted to perform this action");
    }
    private Conflict conflict(IllegalStateException failure) { return new Conflict("LOAN_EXTENSION_STATE_CONFLICT",failure.getMessage()); }
    private View view(LoanExtension extension) {
        return new View(extension.getId(),extension.getLoanHistory().getId(),extension.getRequestedDays(),extension.getStatus(),
                extension.getRequestedAt(),extension.getProcessedAt(),extension.getComment());
    }
    private void notify(User sender,User receiver,LoanExtension extension,String type) {
        var contract=extension.getLoanHistory();
        Map<String,String> content=new HashMap<>();
        content.put("title",contract.getUserBook().getBook().getTitle());
        content.put("sender",sender.getName()); content.put("senderId",sender.getId().toString());
        content.put("userBookId",contract.getUserBook().getId().toString());
        content.put("loanHistoryId",contract.getId().toString()); content.put("extensionId",extension.getId().toString());
        content.put("days",Integer.toString(extension.getRequestedDays())); content.put("dueDate",contract.getDueDate().toString());
        outbox.enqueue(NotificationMessage.builder().receiverId(receiver.getId()).type(type).message(extension.getComment())
                .content(content).timestamp(LocalDateTime.ofInstant(clock.instant(),ZoneId.of("Asia/Seoul"))).build());
    }
}
