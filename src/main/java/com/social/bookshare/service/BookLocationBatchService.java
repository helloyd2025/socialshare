package com.social.bookshare.service;

import java.util.*;
import com.social.bookshare.domain.*;
import com.social.bookshare.dto.request.BookLocationBatchRequest;
import com.social.bookshare.dto.request.BookLocationBatchRequest.Mode;
import com.social.bookshare.repository.*;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookLocationBatchService {
    public record Result(int changedBooks,Mode mode,Long targetPlaceId) {}
    private final UserBookRepository books;
    private final SavedPlaceService places;
    private final LocationRepository locations;
    public BookLocationBatchService(UserBookRepository books,SavedPlaceService places,LocationRepository locations) {
        this.books=books; this.places=places; this.locations=locations;
    }
    @Transactional
    public Result move(Long actor,BookLocationBatchRequest request) {
        var expected=new TreeMap<Long,BookLocationBatchRequest.ExpectedBook>();
        for(var book:request.books()) if(expected.put(book.id(),book)!=null) throw new IllegalArgumentException("Duplicate book IDs");
        // All book locks are acquired in a stable order, before the catalog user lock.
        var selected=new ArrayList<UserBook>();
        for(var entry:expected.entrySet()) {
            var book=books.findByIdForUpdate(entry.getKey()).orElseThrow(() -> new EntityNotFoundException("Book not found"));
            if(!Objects.equals(book.getOwnerId(),actor)) throw new AccessDeniedException("Not your book");
            if(book.getStatus()!=UserBook.Status.AVAILABLE && book.getStatus()!=UserBook.Status.HIDDEN)
                throw new LoanConflictException("One of the selected books cannot be moved");
            if(!Objects.equals(book.getUpdatedAt(),entry.getValue().updatedAt())) throw new LoanConflictException("Book changed; review the selection again");
            selected.add(book);
        }
        var target=places.activeExact(actor,request.targetPlaceId());
        var point=target.getPlace(); var proposed=request.expectedTarget().toValue();
        if(proposed.getVisibility()!=HandoffPlace.Visibility.PUBLIC
            || !Objects.equals(point.getLabel(),proposed.getLabel()) || !Objects.equals(point.getAddress(),proposed.getAddress())
            || !Objects.equals(point.getLat(),proposed.getLat()) || !Objects.equals(point.getLon(),proposed.getLon())
            || !Objects.equals(point.getAvailability(),proposed.getAvailability())) throw new LoanConflictException("Target location changed; review it again");
        boolean handoff=request.mode()!=Mode.STORAGE;
        long precise=selected.stream().filter(b -> b.getHandoffPlace()!=null && b.getHandoffPlace().getVisibility()==HandoffPlace.Visibility.PUBLIC).count();
        boolean hasArea=selected.stream().anyMatch(b -> b.getHandoffPlace()!=null && b.getHandoffPlace().getVisibility()==HandoffPlace.Visibility.AREA);
        if(handoff && precise>0 && !request.confirmExactDisclosure()) throw new IllegalArgumentException("Confirm the new public exact address");
        if(handoff && hasArea && (request.areaLabel()==null || request.areaLabel().isBlank())) throw new IllegalArgumentException("An approximate public region name is required");
        // Validate the complete plan before creating a storage row or editing any book.
        Location storage=null;
        if(request.mode()!=Mode.HANDOFF) storage=locations.getReferenceById(places.resolveStorage(actor,target.getId()).id());
        for(var book:selected) {
            if(storage!=null) book.updateUserBook(storage,book.getComment(),book.getStatus());
            if(handoff) {
                var old=book.getHandoffPlace();
                if(old!=null) book.changeHandoffPlace(HandoffPlace.of(old.getVisibility(),
                    old.getVisibility()==HandoffPlace.Visibility.AREA?request.areaLabel():point.getLabel(),
                    point.getAddress(),point.getLat(),point.getLon(),old.getAvailability()));
                // An unset disclosure stays unset. No book is silently made public.
                book.linkHandoffSource(target);
            }
        }
        return new Result(selected.size(),request.mode(),target.getId());
    }
}
