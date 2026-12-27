package com.social.bookshare.repository;

import java.util.List;
import java.util.Optional;

import org.locationtech.jts.geom.Point;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.social.bookshare.domain.Location;
import com.social.bookshare.domain.User;

public interface LocationRepository extends JpaRepository<Location, Long> {
    @Query("select count(l)>0 from Location l where l.id=:id and (exists(select b.id from UserBook b where b.location.id=l.id) or exists(select g.id from GiveawayHistory g where g.receiverLocation.id=l.id))")
    boolean isReferenced(@Param("id") Long id);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Location l where l.id=:id")
    Optional<Location> findByIdForUpdate(@Param("id") Long id);
	
	public List<Location> findByUser(User user);
	
	public Optional<Location> findById(Long locationId);
	public Optional<Location> findByUserAndLabel(User user, String label);
	public Optional<Location> findByUserAndLocation(User user, Point location);
	
    @Query("SELECT COUNT(l) > 0 FROM Location l WHERE l.user.id = :userId AND l.address = :address")
    public boolean existsByUserIdAndAddress(@Param("userId") Long userId, @Param("address") String address);
	
	@Query(value = "SELECT * FROM user_locations l" +
            " WHERE ST_DWithin(l.location::geography, :userPoint::geography, :distance)" +
            " AND l.is_active = true", 
            nativeQuery = true)
	public List<Location> findNearbyLocations(@Param("userPoint") Point userPoint, @Param("distance") double distance);
}
