package com.social.bookshare.service.impl;

import java.util.List;
import java.util.stream.Collectors;

import org.locationtech.jts.geom.Point;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.social.bookshare.domain.Location;
import com.social.bookshare.domain.User;
import com.social.bookshare.dto.request.LocationRegisterRequest;
import com.social.bookshare.dto.request.LocationUpdateRequest;
import com.social.bookshare.dto.response.UserLocationReponse;
import com.social.bookshare.repository.LocationRepository;
import com.social.bookshare.repository.UserBookRepository;
import com.social.bookshare.service.LocationService;
import com.social.bookshare.utils.EntityMapper;
import com.social.bookshare.utils.GeometryUtils;
import com.social.bookshare.utils.SecurityUtils;

import jakarta.persistence.EntityNotFoundException;

@Service
public class LocationServiceImpl implements LocationService {

	private final LocationRepository locationRepository;
	private final UserBookRepository userBookRepository;
	private final GeometryUtils geometryUtils;
	private final EntityMapper entityMapper;
    private final com.social.bookshare.service.SavedPlaceService savedPlaces;
    
    public LocationServiceImpl(LocationRepository locationRepository, UserBookRepository userBookRepository, 
        GeometryUtils geometryUtils, EntityMapper entityMapper, com.social.bookshare.service.SavedPlaceService savedPlaces) {
        this.savedPlaces=savedPlaces;
    	this.locationRepository = locationRepository;
    	this.userBookRepository = userBookRepository;
    	this.geometryUtils = geometryUtils;
    	this.entityMapper = entityMapper;
    }
    
    @Override
    @Transactional(readOnly = true)
	public List<UserLocationReponse> getUserLocations(Long userId) {
		return locationRepository.findByUser(entityMapper.getReference(User.class, userId)).stream()
				.<UserLocationReponse>map(l -> UserLocationReponse.builder()
						.id(l.getId())
						.label(l.getLabel())
						.address(l.getAddress())
						.location(l.getLocation())
						.isActive(l.isActive())
						.createdAt(l.getCreatedAt())
						.build())
				.collect(Collectors.toList());
	}
    
    @Override
    @Transactional(readOnly = true)
	public Location getUserLocation(Long userId, String label) {
		return locationRepository.findByUserAndLabel(entityMapper.getReference(User.class, userId), label)
				.orElseThrow(() -> new EntityNotFoundException("Location not found"));
	}

	@Override
	@Transactional(readOnly = true)
	public Location getUserLocation(Long userId, double lat, double lon) {
		Point location = geometryUtils.createPoint(lon, lat);
		
		return locationRepository.findByUserAndLocation(entityMapper.getReference(User.class, userId), location)
				.orElseThrow(() -> new EntityNotFoundException("Location not found"));
	}
    
    @Override
    @Transactional
    public Location registerUserLocation(Long userId, LocationRegisterRequest request) {
        validate(request.getLabel(),request.getAddress(),request.getUserLat(),request.getUserLon());
    	Location userLocation = Location.builder()
    			.user(entityMapper.getReference(User.class, userId))
    			.label(request.getLabel())
    			.address(request.getAddress())
    			.location(geometryUtils.createPoint(request.getUserLon(), request.getUserLat()))
    			.isActive(request.isActive())
    			.build();
    	
        Location result=locationRepository.save(userLocation);
        savedPlaces.mirrorStorage(userId,result);
        return result;
    }
    
    @Override
    @Transactional
    public Location registerUserLocation(Long userId, String label, String address, double userLat, double userLon, boolean isActive) {
        validate(label,address,userLat,userLon);
    	Location userLocation = Location.builder()
    			.user(entityMapper.getReference(User.class, userId))
    			.label(label)
    			.address(address)
    			.location(geometryUtils.createPoint(userLon, userLat))
    			.isActive(isActive)
    			.build();
    	
        Location result=locationRepository.save(userLocation);
        savedPlaces.mirrorStorage(userId,result);
        return result;
    }
    
    @Override
    @Transactional
    public void updateUserLocation(Long userId, LocationUpdateRequest request) {
        Location location = locationRepository.findByIdForUpdate(request.getId())
                .orElseThrow(() -> new EntityNotFoundException("Location not found"));
    	
        if (!java.util.Objects.equals(location.getUserId(), userId) || !SecurityUtils.isUser()) { // Credential check
    		throw new AccessDeniedException("Illegal access: " + userId);
    	} else if (userBookRepository.isLocationOccupied(request.getId())) { // Occupied by loan
    		throw new IllegalStateException("The location info occupied by a book currently on loan cannot be changed.");
    	}
    	
//    	location.updateLocation(request.getLabel(), request.getUserLat(), request.getUserLon(), request.getIsActive());
        if(request.getLabel()!=null && request.getLabel().length()>50) throw new IllegalArgumentException("Label too long");
        if(request.getAddress()!=null || request.getUserLat()!=null || request.getUserLon()!=null) {
            validate(request.getLabel(),request.getAddress(),request.getUserLat(),request.getUserLon());
            location.move(request.getAddress(),geometryUtils.createPoint(request.getUserLon(),request.getUserLat()));
        }
    	location.updateLocation(request.getLabel(), request.getIsActive());
        savedPlaces.mirrorStorage(userId,location);
    }
    private void validate(String label,String address,Double lat,Double lon) {
        com.social.bookshare.domain.HandoffPlace.validatePoint(lat,lon);
        if(address==null || address.isBlank() || address.length()>500 || (label!=null && label.length()>50)) throw new IllegalArgumentException("Invalid location");
    }

	@Override
	@Transactional
	public void deleteUserLocation(Long userId, Long locationId) {
		Location location = locationRepository.findByIdForUpdate(locationId)
                .orElseThrow(() -> new EntityNotFoundException("Location not found"));
		
		if (!java.util.Objects.equals(location.getUserId(), userId) || !SecurityUtils.isUser()) { // Credential check
			throw new AccessDeniedException("Illegal access: " + userId);
		} else if (userBookRepository.isLocationOccupied(locationId)) { // Occupied by loan
    		throw new IllegalStateException("The location info occupied by a book currently on loan cannot be changed.");
    	}
		
		if (locationRepository.isReferenced(locationId))
            throw new IllegalStateException("Location is referenced by books or giveaway history; deactivate it instead");
        savedPlaces.detachLegacyStorage(locationId);
        locationRepository.delete(location);
	}
}
