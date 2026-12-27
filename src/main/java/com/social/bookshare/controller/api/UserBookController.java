package com.social.bookshare.controller.api;

import com.social.bookshare.controller.error.ApiException;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.dto.request.BookRegisterRequest;
import com.social.bookshare.dto.request.UserBookUpdateRequest;
import com.social.bookshare.dto.response.BookSearchResult;
import com.social.bookshare.dto.response.UserBookResponse;
import com.social.bookshare.service.UserBookService;

import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.constraints.Positive;

@RestController
@RequestMapping("/api/v1/user-books")
public class UserBookController {
	
	private final UserBookService userBookService;
	
	public UserBookController(UserBookService userBookService) {
		this.userBookService = userBookService;
	}

	@PostMapping("/register/request")
	public ResponseEntity<BookSearchResult> requestRegistration(
			@AuthenticationPrincipal PrincipalDetails principalDetails, 
			@jakarta.validation.Valid @RequestBody BookRegisterRequest request) {
		try {
            return ResponseEntity.ok(userBookService.requestBookRegistration(principalDetails.getId(), request));
		} catch (IllegalArgumentException e) {
            throw ApiException.status(400);
		} catch (AccessDeniedException e) {
            throw ApiException.status(403);
        } catch (EntityNotFoundException e) {
            throw ApiException.status(404);
		} catch (Exception e) {
            throw ApiException.status(500);
		}
	}
	
	@PostMapping("/register/confirm")
	public ResponseEntity<Map<String, String>> confirmRegistration(
	        @AuthenticationPrincipal PrincipalDetails principalDetails,
	        @RequestParam boolean confirm) {
	    try {
	        return ResponseEntity.ok(userBookService.confirmBookRegistration(principalDetails.getId(), confirm));
		} catch (IllegalArgumentException e) {
            throw ApiException.status(400);
        } catch (AccessDeniedException e) {
            throw ApiException.status(403);
        } catch (IllegalStateException e) {
            throw ApiException.status(408);
	    } catch (Exception e) {
            throw ApiException.status(500);
	    }
	}
	
	@GetMapping("/inventory")
	public ResponseEntity<List<UserBookResponse>> getUserBooks(@AuthenticationPrincipal PrincipalDetails principalDetails) {
		return ResponseEntity.ok(userBookService.getUserBooks(principalDetails.getId()));
	}
	
	@PatchMapping("/inventory/update")
	public ResponseEntity<Void> updateUserBook(
			@AuthenticationPrincipal PrincipalDetails principalDetails,
			@jakarta.validation.Valid @RequestBody UserBookUpdateRequest request) {
		try {
			userBookService.updateUserBook(principalDetails.getId(), request);
			return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
		} catch (AccessDeniedException e) {
            throw ApiException.status(403);
        } catch (IllegalStateException e) {
            throw ApiException.status(409);
        } catch (EntityNotFoundException e) {
            throw ApiException.status(404);
        } catch (IllegalArgumentException e) {
            throw ApiException.status(400);
		} catch (Exception e) {
            throw ApiException.status(500);
		}
	}
	
	@DeleteMapping("/inventory/{userBookId}/delete")
	public ResponseEntity<Void> deleteUserBook(
			@AuthenticationPrincipal PrincipalDetails principalDetails,
			@PathVariable @Positive Long userBookId) {
		try {
			userBookService.deleteUserBook(principalDetails.getId(), userBookId);
			return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
		} catch (AccessDeniedException e) {
            throw ApiException.status(403);
        } catch (IllegalStateException e) {
            throw ApiException.status(409);
        } catch (EntityNotFoundException e) {
            throw ApiException.status(404);
        } catch (IllegalArgumentException e) {
            throw ApiException.status(400);
		} catch (Exception e) {
            throw ApiException.status(500);
		}
	}
}
