package com.social.bookshare.service;

import java.util.List;
import java.util.Objects;
import com.social.bookshare.domain.*;
import com.social.bookshare.repository.*;
import com.social.bookshare.utils.GeometryUtils;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SavedPlaceService {
    public record View(Long id,HandoffPlace place) {}
    public record MyView(Long id,HandoffPlace place,Long storageLocationId,boolean active,long storedBookCount,boolean locked,boolean referenced,boolean requiresExactLocation) {}
    public record StorageView(Long id,String label,String address,double lat,double lon,@com.fasterxml.jackson.annotation.JsonProperty("is_active") boolean active) {}
    private final SavedPlaceRepository places;
    private final UserRepository users;
    private final LocationRepository locations;
    private final UserBookRepository books;
    private final GeometryUtils geometry;
    public SavedPlaceService(SavedPlaceRepository places,UserRepository users,LocationRepository locations,UserBookRepository books,GeometryUtils geometry) {
        this.places=places; this.users=users; this.locations=locations; this.books=books; this.geometry=geometry;
    }
    @Transactional(readOnly=true)
    public List<View> list(Long actor) { actor(actor); return places.findByUserIdOrderByIdDesc(actor).stream().map(this::view).toList(); }
    public List<MyView> managedList(Long actor) {
        // Also covers locations created by compatible legacy clients or imports.
        User user=lock(actor);
        for(var storage:locations.findByUser(user)) if(places.findByStorageId(storage.getId()).isEmpty()) mirrorStorage(actor,storage);
        return places.findByUserIdOrderByIdDesc(actor).stream().map(this::managedView).toList();
    }
    @Transactional(readOnly=true)
    public MyView managed(Long actor,Long id) { actor(actor); return managedView(owned(actor,id)); }
    public View remember(Long actor,HandoffPlace place) {
        return create(actor,place,true);
    }
    public SavedPlace rememberExactSource(Long actor,com.social.bookshare.dto.request.HandoffPlaceRequest request) {
        var saved=remember(actor,request.toPrivateValue());
        return owned(actor,saved.id());
    }
    private void requireExact(HandoffPlace place) {
        if(place.getVisibility()!=HandoffPlace.Visibility.PUBLIC)
            throw new IllegalArgumentException("Saved locations require an exact address and coordinates; choose disclosure on the book");
    }
    public View create(Long actor,HandoffPlace place,boolean active) {
        User user=lock(actor); requireExact(place);
        var existing=places.findByUserIdOrderByIdDesc(actor).stream().filter(p -> same(p.getPlace(),place)).findFirst();
        // Automatic capture must not rename a user's existing catalog entry.
        return view(existing.orElseGet(() -> { var row=new SavedPlace(user,place); row.setActive(active); return places.save(row); }));
    }
    public View update(Long actor,Long id,HandoffPlace place) { return update(actor,id,place,null); }
    public View update(Long actor,Long id,HandoffPlace place,Boolean active) {
        lock(actor); SavedPlace row=owned(actor,id); requireExact(place);
        if(books.isHandoffSourceOccupied(id)) throw new LoanConflictException("Location is used by an active transaction");
        var duplicate=places.findByUserIdOrderByIdDesc(actor).stream().filter(p -> !p.getId().equals(id) && same(p.getPlace(),place)).findFirst();
        if(duplicate.isPresent()) throw new LoanConflictException("Location already saved");
        var storage=lockedStorage(row);
        if(storage!=null) {
            if(books.isLocationOccupied(storage.getId())) throw new LoanConflictException("Location is used by an active transaction");
            storage.move(place.getAddress(),geometry.createPoint(place.getLon(),place.getLat()));
            storage.updateLocation(shortLabel(place.getLabel()),active==null?storage.isActive():active);
        }
        row.update(place); if(active!=null) row.setActive(active);
        return view(row);
    }
    public void delete(Long actor,Long id) {
        lock(actor); var row=owned(actor,id); var storage=lockedStorage(row);
        if(books.referencesHandoffSource(id) || (storage!=null && locations.isReferenced(storage.getId()))) throw new LoanConflictException("Location is still referenced; deactivate instead");
        places.delete(row); places.flush(); if(storage!=null) locations.delete(storage);
    }
    public SavedPlace activeExact(Long actor,Long id) {
        lock(actor); var row=owned(actor,id);
        if(!row.isActive() || row.getPlace().getVisibility()!=HandoffPlace.Visibility.PUBLIC)
            throw new LoanConflictException("An active exact location is required");
        return row;
    }
    public StorageView resolveStorage(Long actor,Long id) {
        User user=lock(actor); var row=owned(actor,id); var p=row.getPlace();
        if(!row.isActive() || p.getVisibility()!=HandoffPlace.Visibility.PUBLIC) throw new LoanConflictException("An active precise location is required");
        if(row.getStorage()==null) {
            var storage=Location.builder().user(user).label(shortLabel(p.getLabel())).address(p.getAddress())
                .location(geometry.createPoint(p.getLon(),p.getLat())).isActive(true).build();
            row.bindStorage(locations.save(storage));
        }
        var storage=row.getStorage();
        if(!storage.isActive()) throw new LoanConflictException("Storage location inactive");
        return new StorageView(storage.getId(),storage.getLabel(),storage.getAddress(),storage.getLocation().getY(),storage.getLocation().getX(),storage.isActive());
    }
    // Existing storage row is already locked by the legacy update API. Do not
    // acquire the user lock here: canonical edits take user -> location locks.
    public void mirrorStorage(Long actor,Location storage) {
        if(!Objects.equals(storage.getUserId(),actor)) throw new AccessDeniedException("Not your location");
        var p=HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,
            storage.getLabel()==null || storage.getLabel().isBlank()?"위치 "+storage.getId():storage.getLabel(),
            storage.getAddress(),storage.getLocation().getY(),storage.getLocation().getX(),null);
        var linked=places.findByStorageId(storage.getId());
        if(linked.isPresent()) {
            var row=linked.get(); row.update(HandoffPlace.of(p.getVisibility(),p.getLabel(),p.getAddress(),p.getLat(),p.getLon(),row.getPlace().getAvailability())); row.setActive(storage.isActive()); return;
        }
        User user=users.findById(actor).orElseThrow(() -> new EntityNotFoundException("User not found"));
        if(user.getRole()!=User.Role.USER) throw new AccessDeniedException("User required");
        var row=places.findByUserIdOrderByIdDesc(actor).stream().filter(s -> s.getStorage()==null && same(s.getPlace(),p)).findFirst().orElseGet(() -> new SavedPlace(user,p));
        row.bindStorage(storage); row.setActive(storage.isActive()); places.save(row);
    }
    public void detachLegacyStorage(Long id) { places.findByStorageId(id).ifPresent(row -> { if(books.referencesHandoffSource(row.getId())) throw new LoanConflictException("Location is still linked to a book"); places.delete(row); }); places.flush(); }
    private Location lockedStorage(SavedPlace row) {
        return row.getStorage()==null?null:locations.findByIdForUpdate(row.getStorage().getId()).orElseThrow(() -> new EntityNotFoundException("Location not found"));
    }
    private User lock(Long actor) {
        User user=users.findByIdForLocationSave(actor).orElseThrow(() -> new EntityNotFoundException("User not found"));
        if(user.getRole()!=User.Role.USER) throw new AccessDeniedException("User required"); return user;
    }
    private void actor(Long actor) { if(actor==null || users.findById(actor).map(User::getRole).orElse(null)!=User.Role.USER) throw new AccessDeniedException("User required"); }
    private SavedPlace owned(Long actor,Long id) {
        SavedPlace row=places.findById(id).orElseThrow(() -> new EntityNotFoundException("Saved location not found"));
        if(!Objects.equals(row.getUserId(),actor)) throw new AccessDeniedException("Not your saved location"); return row;
    }
    private boolean same(HandoffPlace a,HandoffPlace b) {
        return a.getVisibility()==b.getVisibility() && Math.round(a.getLat()*1e6)==Math.round(b.getLat()*1e6) && Math.round(a.getLon()*1e6)==Math.round(b.getLon()*1e6)
            && Objects.equals(a.getAddress(),b.getAddress());
    }
    private String shortLabel(String label) { return label.substring(0,Math.min(50,label.length())); }
    private View view(SavedPlace row) { return new View(row.getId(),row.getPlace()); }
    private MyView managedView(SavedPlace row) {
        Long storageId=row.getStorage()==null?null:row.getStorage().getId();
        return new MyView(row.getId(),row.getPlace(),storageId,row.isActive() && row.getPlace().getVisibility()==HandoffPlace.Visibility.PUBLIC,storageId==null?0:books.countStoredAt(storageId),books.isHandoffSourceOccupied(row.getId()) || (storageId!=null && books.isLocationOccupied(storageId)),books.referencesHandoffSource(row.getId()) || (storageId!=null && locations.isReferenced(storageId)),row.getPlace().getVisibility()==HandoffPlace.Visibility.AREA);
    }
}
