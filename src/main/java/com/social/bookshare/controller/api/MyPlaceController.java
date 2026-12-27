package com.social.bookshare.controller.api;

import java.util.List;
import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.dto.request.HandoffPlaceRequest;
import com.social.bookshare.service.SavedPlaceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/my-places")
public class MyPlaceController {
    public record Request(@Valid @NotNull HandoffPlaceRequest place,@NotNull Boolean active) {}
    private final SavedPlaceService service;
    public MyPlaceController(SavedPlaceService service) { this.service=service; }
    @GetMapping public List<SavedPlaceService.MyView> list(@AuthenticationPrincipal PrincipalDetails actor) { return service.managedList(actor.getId()); }
    @PostMapping public SavedPlaceService.MyView save(@AuthenticationPrincipal PrincipalDetails actor,@Valid @RequestBody Request request) {
        var row=service.create(actor.getId(),request.place().toValue(),request.active()); return service.managed(actor.getId(),row.id());
    }
    @PatchMapping("/{id}") public SavedPlaceService.MyView update(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id,@Valid @RequestBody Request request) {
        service.update(actor.getId(),id,request.place().toValue(),request.active()); return service.managed(actor.getId(),id);
    }
    @DeleteMapping("/{id}") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id) { service.delete(actor.getId(),id); }
    @PostMapping("/{id}/storage") public SavedPlaceService.StorageView storage(@AuthenticationPrincipal PrincipalDetails actor,@PathVariable Long id) { return service.resolveStorage(actor.getId(),id); }
}
