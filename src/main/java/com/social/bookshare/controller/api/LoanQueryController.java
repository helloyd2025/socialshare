package com.social.bookshare.controller.api;

import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.service.LoanQueryService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class LoanQueryController {
    private final LoanQueryService queries;
    public LoanQueryController(LoanQueryService queries) { this.queries=queries; }
    @GetMapping("/loan-applications")
    public Object applications(@AuthenticationPrincipal PrincipalDetails user,
            @RequestParam(required=false) Long userBookId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return queries.applications(user.getId(),userBookId,page,size);
    }
    @GetMapping("/loan-applications/{id}")
    public Object application(@AuthenticationPrincipal PrincipalDetails user,@PathVariable Long id) { return queries.application(user.getId(),id); }
    @GetMapping("/loans")
    public Object contracts(@AuthenticationPrincipal PrincipalDetails user,
            @RequestParam(required=false) Long userBookId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return queries.contracts(user.getId(),userBookId,page,size);
    }
    @GetMapping("/loans/{id}")
    public Object contract(@AuthenticationPrincipal PrincipalDetails user,@PathVariable Long id) { return queries.contract(user.getId(),id); }
}
