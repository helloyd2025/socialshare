package com.social.bookshare.controller.api;

import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.service.TransactionLocationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class TransactionLocationController {
    public record Proposal(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=120) String label,
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=500) String address,
            @jakarta.validation.constraints.NotNull Double lat,@jakarta.validation.constraints.NotNull Double lon,
            @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.AssertTrue Boolean shareWithParticipant) {}
    public record Confirmation(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Min(1) Integer revision) {}
    private final TransactionLocationService service;
    public TransactionLocationController(TransactionLocationService service) { this.service=service; }
    @GetMapping("/loans/{id}/location")
    public TransactionLocationService.View loan(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id) { return service.loan(actor.getId(),id); }
    @GetMapping("/giveaways/{id}/location")
    public TransactionLocationService.View giveaway(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id) { return service.giveaway(actor.getId(),id); }
    @PutMapping("/loans/{id}/location")
    public TransactionLocationService.View proposeLoan(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id,@jakarta.validation.Valid @RequestBody Proposal request) { return service.proposeLoan(actor.getId(),id,request.label(),request.address(),request.lat(),request.lon()); }
    @PutMapping("/giveaways/{id}/location")
    public TransactionLocationService.View proposeGiveaway(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id,@jakarta.validation.Valid @RequestBody Proposal request) { return service.proposeGiveaway(actor.getId(),id,request.label(),request.address(),request.lat(),request.lon()); }
    @PostMapping("/loans/{id}/location/confirm")
    public TransactionLocationService.View confirmLoan(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id,@jakarta.validation.Valid @RequestBody Confirmation request) { return service.confirmLoan(actor.getId(),id,request.revision()); }
    @PostMapping("/giveaways/{id}/location/confirm")
    public TransactionLocationService.View confirmGiveaway(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id,@jakarta.validation.Valid @RequestBody Confirmation request) { return service.confirmGiveaway(actor.getId(),id,request.revision()); }
    @PostMapping("/loans/{id}/cancel")
    public org.springframework.http.ResponseEntity<Void> cancelLoan(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id) { service.cancelLoan(actor.getId(),id); return org.springframework.http.ResponseEntity.noContent().build(); }
}
