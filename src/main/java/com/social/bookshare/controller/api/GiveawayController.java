package com.social.bookshare.controller.api;

import java.util.*;
import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.service.GiveawayService;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class GiveawayController {
    public record Request(@NotNull @Positive Long receiverLocationId,@Size(max=1000) String comment) {}
    private final GiveawayService service;
    public GiveawayController(GiveawayService service) { this.service=service; }
    @PostMapping("/user-books/{userBookId}/giveaways/requests")
    public ResponseEntity<GiveawayService.View> request(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long userBookId,
            @Valid @RequestBody Request request) {
        return ResponseEntity.status(201).body(service.request(actor.getId(),userBookId,request.receiverLocationId(),request.comment()));
    }
    @GetMapping("/user-books/{userBookId}/giveaways/requests")
    public Object requests(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long userBookId,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.giverRequests(actor.getId(),userBookId,page,size);
    }
    @PostMapping("/giveaways/{giveawayId}/{action}")
    public GiveawayService.View process(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long giveawayId,@PathVariable String action) {
        return service.process(actor.getId(),giveawayId,GiveawayService.Action.valueOf(action.toUpperCase(Locale.ROOT)));
    }
    @GetMapping("/giveaways/{giveawayId}")
    public GiveawayService.View get(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long giveawayId) {
        return service.get(actor.getId(),giveawayId);
    }
    @GetMapping("/giveaways")
    public Object list(@AuthenticationPrincipal PrincipalDetails actor,@RequestParam(required=false) Long userBookId,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return service.list(actor.getId(),userBookId,page,size);
    }
}
