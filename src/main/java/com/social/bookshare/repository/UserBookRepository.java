package com.social.bookshare.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.social.bookshare.domain.Location;
import com.social.bookshare.domain.User;
import com.social.bookshare.domain.UserBook;
import com.social.bookshare.domain.UserBook.Status;

public interface UserBookRepository extends JpaRepository<UserBook, Long> {
    @Query("select count(b)>0 from UserBook b where b.handoffSource.id=:id")
    boolean referencesHandoffSource(@Param("id") Long id);
    @Query("select count(b)>0 from UserBook b where b.handoffSource.id=:id and b.status in (com.social.bookshare.domain.UserBook.Status.PENDING_LOAN,com.social.bookshare.domain.UserBook.Status.LOANED,com.social.bookshare.domain.UserBook.Status.PENDING_RETURN,com.social.bookshare.domain.UserBook.Status.PENDING_GIVEAWAY)")
    boolean isHandoffSourceOccupied(@Param("id") Long id);
    @Query("select count(b) from UserBook b where b.location.id=:id")
    long countStoredAt(@Param("id") Long id);
    @Query("select count(b)>0 from UserBook b where b.id=:id and (exists(select h.id from LoanHistory h where h.userBook.id=b.id) or exists(select a.id from LoanApplication a where a.userBook.id=b.id) or exists(select g.id from GiveawayHistory g where g.userBook.id=b.id))")
    boolean hasTransactionHistory(@Param("id") Long id);

	public Optional<UserBook> findById(Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from UserBook b where b.id = :id")
    Optional<UserBook> findByIdForUpdate(@Param("id") Long id);
	
	public List<UserBook> findByOwner(User owner);
	public List<UserBook> findByLocation(Location location);
	
	public List<UserBook> findByOwnerAndStatus(User owner, Status status);
	public List<UserBook> findByLocationAndStatus(Location location, Status status);
	
	@Query(value = "SELECT COUNT(ub) > 0 FROM UserBook ub"
			+ " WHERE ub.location.id = :locationId"
			+ " AND ub.status IN (com.social.bookshare.domain.UserBook.Status.PENDING_LOAN, "
			+ "					  com.social.bookshare.domain.UserBook.Status.LOANED,"
			+ "                   com.social.bookshare.domain.UserBook.Status.PENDING_RETURN, com.social.bookshare.domain.UserBook.Status.PENDING_GIVEAWAY)")
	public boolean isLocationOccupied(@Param("locationId") Long locationId);
}
