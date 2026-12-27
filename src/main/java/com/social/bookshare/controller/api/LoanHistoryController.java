package com.social.bookshare.controller.api;

import com.social.bookshare.controller.error.ApiException;

import java.util.Locale;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.service.LoanHistoryService;
import com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction;
import jakarta.persistence.EntityNotFoundException;

@RestController
@RequestMapping("/api/v1/books/{userBookId}")
public class LoanHistoryController {
    private final LoanHistoryService loans;
    public LoanHistoryController(LoanHistoryService loans) { this.loans=loans; }
    @PostMapping("/loan/{actionType}")
    public ResponseEntity<?> handleLoanAction(@AuthenticationPrincipal PrincipalDetails principal,
            @PathVariable Long userBookId, @PathVariable String actionType,
            @RequestParam(value="owner_id",required=false) Long legacyOwnerId,
            @RequestParam(value="loaner_id",required=false) Long borrowerId,
            @RequestParam(required=false) String comment,
            @RequestParam(required=false) String loanDays) {
        if (principal==null) throw ApiException.status(401);
        if (loanDays!=null) throw new ApiException(400,"LOAN_PERIOD_NOT_ACCEPTED","loanDays를 제거하세요. 대여 기간은 소유자의 도서 설정을 사용합니다.");
        try {
            LoanAction action=LoanAction.valueOf(actionType.toUpperCase(Locale.ROOT));
            loans.processAction(userBookId,principal.getId(),borrowerId,action,comment);
            return ResponseEntity.ok().build();
        } catch (AccessDeniedException error) { throw ApiException.status(403); }
        catch (EntityNotFoundException error) { throw ApiException.status(404); }
        catch (IllegalArgumentException error) { throw ApiException.status(400); }
        catch (com.social.bookshare.service.LoanPickupExpiredException error) { throw error; }
        catch (IllegalStateException error) { throw ApiException.status(409); }
    }
}
