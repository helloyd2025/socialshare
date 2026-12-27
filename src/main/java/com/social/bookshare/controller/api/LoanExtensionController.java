package com.social.bookshare.controller.api;

import java.util.Locale;
import java.util.Map;
import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.service.LoanExtensionService;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/loans/{loanHistoryId}/extensions")
public class LoanExtensionController {
    public record Request(@NotNull @Min(1) @Max(14) Integer requestedDays,@Size(max=1000) String comment) {}
    private final LoanExtensionService service;
    public LoanExtensionController(LoanExtensionService service) { this.service=service; }
    @PostMapping
    public ResponseEntity<LoanExtensionService.View> request(@AuthenticationPrincipal PrincipalDetails actor,
            @PathVariable Long loanHistoryId,@Valid @RequestBody Request request) {
        return ResponseEntity.status(201).body(service.request(actor.getId(),loanHistoryId,request.requestedDays(),request.comment()));
    }
    @PostMapping("/{extensionId}/{action}")
    public LoanExtensionService.View process(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long loanHistoryId,
            @PathVariable Long extensionId,@PathVariable String action) {
        return service.process(actor.getId(),loanHistoryId,extensionId,LoanExtensionService.Action.valueOf(action.toUpperCase(Locale.ROOT)));
    }
    @GetMapping
    public Object list(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long loanHistoryId,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.list(actor.getId(),loanHistoryId,page,size);
    }
}
