package com.social.bookshare.service.impl;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.social.bookshare.domain.Book;
import com.social.bookshare.domain.Location;
import com.social.bookshare.domain.User;
import com.social.bookshare.domain.UserBook;
import com.social.bookshare.domain.UserBook.Status;
import com.social.bookshare.dto.request.BookRegisterRequest;
import com.social.bookshare.dto.request.UserBookRegisterRequest;
import com.social.bookshare.dto.request.UserBookUpdateRequest;
import com.social.bookshare.dto.response.BookSearchResult;
import com.social.bookshare.dto.response.UserBookResponse;
import com.social.bookshare.repository.UserBookRepository;
import com.social.bookshare.service.BookService;
import com.social.bookshare.service.LocationService;
import com.social.bookshare.service.UserBookService;
import com.social.bookshare.utils.EntityMapper;
import com.social.bookshare.utils.SecurityUtils;

import jakarta.persistence.EntityNotFoundException;

@Service
public class UserBookServiceImpl implements UserBookService {

	private final UserBookRepository userBookRepository;
	private final BookService bookService;
	private final LocationService locationService;
	private final EntityMapper entityMapper;
	private final RedissonClient redissonClient;
    private final com.social.bookshare.service.SavedPlaceService savedPlaces;
	
	private static final String PENDING_REGISTRATION_PREFIX = "USER_BOOK:REGISTRATION:REQUEST:";

	public UserBookServiceImpl(UserBookRepository userBookRepository, BookService bookService, LocationService locationService, 
			EntityMapper entityMapper, RedissonClient redissonClient, com.social.bookshare.service.SavedPlaceService savedPlaces) {
        this.savedPlaces=savedPlaces;
		this.userBookRepository = userBookRepository;
		this.bookService = bookService;
		this.locationService = locationService;
		this.entityMapper = entityMapper;
		this.redissonClient = redissonClient;
	}

	@Override
	@Transactional
	public BookSearchResult requestBookRegistration(Long userId, BookRegisterRequest request) {
		new com.social.bookshare.domain.SharingPolicy(request.getShareType(), request.getLoanPeriodDays());
        UserBook.validateEditableStatus(request.getStatus() == null ? Status.AVAILABLE : Status.valueOf(request.getStatus().strip().toUpperCase()));
        if(request.getHandoffPlace()!=null) { request.getHandoffPlace().toPrivateValue(); request.getHandoffPlace().toValue(); }
        String isbn13 = request.getIsbn13();
		String title = request.getTitle();
		Short volume = request.getVolume();
		String className = request.getClassName();
		String author = request.getAuthor();
		String publisher = request.getPublisher();
		String label = request.getLabel();
		String address = request.getAddress();
		Double userLat = request.getUserLat();
		Double userLon = request.getUserLon();

		// request must have either ISBN only or others all
		boolean hasIsbn = isbn13 != null && !isbn13.isBlank();
		boolean hasDetails = Stream.of(title, className, author, publisher).allMatch(s -> s != null && !s.isBlank());
		// request must have either lon-lat pair or label
		boolean hasLabel = label != null && !label.isBlank();
		boolean hasLatLon = Stream.of(userLat, userLon).allMatch(d -> d != null);
        boolean hasLocationId=request.getLocationId()!=null;
		
		if (!((hasIsbn && !hasDetails) || (!hasIsbn && hasDetails)) 
			|| ((hasLabel?1:0)+(hasLatLon?1:0)+(hasLocationId?1:0)!=1)) {
			throw new IllegalArgumentException("Invalid register request");
		}
		
		BookSearchResult suggestedBook;
		Long locationId;
		
		// 1. Books (DB private before API libraries)
		List<BookSearchResult> searchResults = bookService.searchPrivateBooks(isbn13, title, volume, className, author, publisher, true);
		
		if (isbn13 != null && searchResults.isEmpty()) {
			searchResults = bookService.searchLibraryBooks(isbn13, null, null, null, null, 1);
		}

		if (!searchResults.isEmpty()) {
			suggestedBook = searchResults.get(0);
		} else {
			if (isbn13 != null) {
				throw new EntityNotFoundException("Book Not Found");
			} else 
				suggestedBook = new BookSearchResult(title, volume, className, author, publisher, isbn13, request.getImageUrl(), true);
		}
		request.setBookSearchResult(suggestedBook);
		
		// 2. User_locations
		if (hasLocationId) {
            validateLocation(userId,request.getLocationId());
            locationId=request.getLocationId();
        } else if (label != null) { // Register with saved location
			locationId = locationService.getUserLocation(userId, label).getId();
		} else { // Register with current location
			locationId = locationService.registerUserLocation(userId, null, address, userLat, userLon, true).getId();
		}
		request.setLocationId(locationId);
		
		RBucket<BookRegisterRequest> pendingBucket = redissonClient.getBucket(PENDING_REGISTRATION_PREFIX + userId);
        pendingBucket.set(request, Duration.ofMinutes(10)); // User must confirm within 10 minutes
        
        return suggestedBook;
	}

	@Override
	@Transactional
	public Map<String, String> confirmBookRegistration(Long userId, boolean confirm) {
	    RBucket<BookRegisterRequest> pendingBucket = redissonClient.getBucket(PENDING_REGISTRATION_PREFIX + userId);
	    BookRegisterRequest originalRequest = pendingBucket.get();
	    
	    if (originalRequest == null) {
	    	throw new IllegalStateException("Invalid or revoked request");
	    }
	    try {
	    	Map<String, String> response = new HashMap<>();
		    
		    if (confirm) {
                new com.social.bookshare.domain.SharingPolicy(originalRequest.getShareType(), originalRequest.getLoanPeriodDays());
		    	Long bookId;
		    	Long locationId;
		    	
				if (originalRequest.isFirstBook()) {
					// books
					bookId = bookService.registerBook(originalRequest).getId();
					originalRequest.setBookId(bookId);
				} else {
					bookId = bookService.getBook(originalRequest.getIsbn13()).getId();
				}
				
                locationId = originalRequest.getLocationId();
                validateLocation(userId, locationId);

				// user_books
				UserBookRegisterRequest ubRequest = UserBookRegisterRequest.builder()
						.locationId(locationId)
						.bookId(bookId)
						.comment(originalRequest.getComment())
						.status(originalRequest.getStatus() == null ? "AVAILABLE" : originalRequest.getStatus())
                        .shareType(originalRequest.getShareType())
                        .loanPeriodDays(originalRequest.getLoanPeriodDays())
						.build();
				
			UserBook registered = this.registerUserBook(userId, ubRequest);
                if (originalRequest.getHandoffPlace()!=null) {
                    var place=originalRequest.getHandoffPlace().toValue();
                    registered.changeHandoffPlace(place);
                    registered.linkHandoffSource(savedPlaces.rememberExactSource(userId,originalRequest.getHandoffPlace()));
                }
		    	
	    		response.put("title", originalRequest.getTitle());
	    		response.put("firstBook", originalRequest.isFirstBook().toString());
		    	
		        return response;
		    } else {
		        return null;
		    }
	    } finally {
	    	pendingBucket.delete();
	    }
	}

	@Override
	@Transactional
	public UserBook registerUserBook(Long userId, UserBookRegisterRequest request) {
		new com.social.bookshare.domain.SharingPolicy(request.getShareType(), request.getLoanPeriodDays());
        UserBook.validateEditableStatus(request.getStatus() == null ? Status.AVAILABLE : request.getStatus());
        validateLocation(userId, request.getLocationId());
        UserBook ub = UserBook.builder()
				.owner(entityMapper.getReference(User.class, userId))
				.location(entityMapper.getReference(Location.class, request.getLocationId()))
				.book(entityMapper.getReference(Book.class, request.getBookId()))
				.comment(request.getComment())
				.status(request.getStatus() == null ? Status.AVAILABLE : request.getStatus())
                .shareType(request.getShareType())
                .loanPeriodDays(request.getLoanPeriodDays())
				.build();
		
		return userBookRepository.save(ub);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<UserBookResponse> getUserBooks(Long userId) {
		return userBookRepository.findByOwner(entityMapper.getReference(User.class, userId)).stream()
				.<UserBookResponse>map(ub -> UserBookResponse.builder()
						.id(ub.getId())
						.location(ub.getLocation())
						.book(ub.getBook())
						.comment(ub.getComment())
//						.loanerEmail(loanHistoryRepository.findCurrentOccupantEmail(ub.getId()).orElse(null))
						.status(ub.getStatus())
                        .shareType(ub.getShareType())
                        .loanPeriodDays(ub.getLoanPeriodDays())
                        .handoffPlace(ub.getHandoffPlace())
                        .handoffSourcePlace(ub.getHandoffSource()==null?null:ub.getHandoffSource().getPlace())
                        .handoffSourcePlaceId(ub.getHandoffSource()==null?null:ub.getHandoffSource().getId())
						.updatedAt(ub.getUpdatedAt())
						.build())
				.collect(Collectors.toList());
	}

	@Override
	@Transactional
	public void updateUserBook(Long userId, UserBookUpdateRequest request) {
		UserBook userBook = userBookRepository.findByIdForUpdate(request.getId())
				.orElseThrow(() -> new EntityNotFoundException("User book not found"));
		
		if (!java.util.Objects.equals(userBook.getOwnerId(), userId) || !SecurityUtils.isUser()) { // Credential check
			throw new AccessDeniedException("Illegal access: " + userId);
		} else if (userBook.isOccupied()) { // Loan status check
			throw new IllegalStateException("A book info on loan cannot be changed.");
		}
		
		new com.social.bookshare.domain.SharingPolicy(request.getShareType(), request.getLoanPeriodDays());
        Status nextStatus = request.getStatus() == null ? userBook.getStatus() : Status.valueOf(request.getStatus().strip().toUpperCase());
        UserBook.validateEditableStatus(nextStatus);
        if (request.getLocationId() == null && request.getAddress() == null) {
            request.setLocationId(userBook.getLocationId());
        }
        if (request.getLocationId() == null) {
			// Register location
			Long locationId = locationService.registerUserLocation(userId, 
					null, request.getAddress(), request.getUserLat(), request.getUserLon(), true).getId();
			request.setLocationId(locationId);
		}
		
		validateLocation(userId, request.getLocationId());
        userBook.changeSharingPolicy(request.getShareType(), request.getLoanPeriodDays());
        if(request.getHandoffPlace()!=null) userBook.changeHandoffPlace(request.getHandoffPlace().toValue());
        userBook.updateUserBook(
				entityMapper.getReference(Location.class, request.getLocationId()), 
				request.getComment(), 
				nextStatus
			);
        if(request.getHandoffPlace()!=null) userBook.linkHandoffSource(savedPlaces.rememberExactSource(userId,request.getHandoffPlace()));
	}

    private void validateLocation(Long userId, Long locationId) {
        Location location = entityMapper.getReference(Location.class, locationId);
        if (location == null || !java.util.Objects.equals(location.getUserId(), userId) || !location.isActive())
            throw new AccessDeniedException("Location must be active and owned by the current user");
    }

	@Override
	@Transactional
	public void deleteUserBook(Long userId, Long userBookId) {
		UserBook userBook = userBookRepository.findByIdForUpdate(userBookId)
				.orElseThrow(() -> new EntityNotFoundException("User book not found"));
		
		if (!java.util.Objects.equals(userBook.getOwnerId(), userId) || !SecurityUtils.isUser()) { // Credential check
			throw new AccessDeniedException("Illegal access: " + userId);
		} else if (userBook.isOccupied()) { // Loan status check
			throw new IllegalStateException("A book info on loan cannot be changed.");
		}
		
        if (userBookRepository.hasTransactionHistory(userBookId))
            throw new IllegalStateException("Book with transaction history cannot be deleted; hide it instead");
		userBookRepository.delete(userBook);
	}
}
