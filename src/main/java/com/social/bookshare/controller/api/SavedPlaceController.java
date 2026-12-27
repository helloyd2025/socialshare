package com.social.bookshare.controller.api;

import java.util.List;
import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.dto.request.HandoffPlaceRequest;
import com.social.bookshare.service.SavedPlaceService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/saved-places")
public class SavedPlaceController {
    private final SavedPlaceService service;
    public SavedPlaceController(SavedPlaceService service) { this.service=service; }
    @GetMapping public List<SavedPlaceService.View> list(@AuthenticationPrincipal PrincipalDetails actor) { return service.list(actor.getId()); }
    @PostMapping public SavedPlaceService.View save(@AuthenticationPrincipal PrincipalDetails actor,@Valid @RequestBody HandoffPlaceRequest place) { return service.remember(actor.getId(),place.toValue()); }
    @PatchMapping("/{id}") public SavedPlaceService.View update(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id,@Valid @RequestBody HandoffPlaceRequest place) { return service.update(actor.getId(),id,place.toValue()); }
    @DeleteMapping("/{id}") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id) { service.delete(actor.getId(),id); }
}
