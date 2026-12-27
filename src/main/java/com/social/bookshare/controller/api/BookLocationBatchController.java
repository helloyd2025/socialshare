package com.social.bookshare.controller.api;

import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.dto.request.BookLocationBatchRequest;
import com.social.bookshare.service.BookLocationBatchService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/user-books/inventory/locations")
public class BookLocationBatchController {
    private final BookLocationBatchService service;
    public BookLocationBatchController(BookLocationBatchService service) { this.service=service; }
    @PostMapping("/batch")
    public BookLocationBatchService.Result move(@AuthenticationPrincipal PrincipalDetails actor,@Valid @RequestBody BookLocationBatchRequest request) {
        return service.move(actor.getId(),request);
    }
}
