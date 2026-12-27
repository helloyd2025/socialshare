package com.social.bookshare.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.social.bookshare.domain.LoanHistory;
import com.social.bookshare.domain.User;

public interface LoanHistoryRepository extends JpaRepository<LoanHistory, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from LoanHistory h where h.userBook.id=:book and h.loanStatus=com.social.bookshare.domain.LoanHistory.LoanStatus.APPROVED")
    Optional<LoanHistory> findApprovedForUpdate(@Param("book") Long book);
    @Query("select h.userBook.id from LoanHistory h where h.loanStatus=com.social.bookshare.domain.LoanHistory.LoanStatus.APPROVED and h.pickupExpiresAt<=:now order by h.userBook.id")
    java.util.List<Long> findExpiredPickupBookIds(@Param("now") java.time.Instant now,org.springframework.data.domain.Pageable page);
    @Query("select h.userBook.id from LoanHistory h where h.id=:id")
    Optional<Long> findUserBookId(@Param("id") Long id);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from LoanHistory h where h.id=:id")
    Optional<LoanHistory> findByIdForUpdate(@Param("id") Long id);
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths={"owner","loaner","userBook"})
    @Query("select h from LoanHistory h where (h.owner.id=:actor or h.loaner.id=:actor) and (:book is null or h.userBook.id=:book)")
    org.springframework.data.domain.Page<LoanHistory> findVisible(@Param("actor") Long actor,@Param("book") Long book,org.springframework.data.domain.Pageable page);

	@Query(value = "SELECT lh.loaner FROM LoanHistory lh"
			+ " WHERE lh.userBook.id = :userBookId"
			+ " AND lh.returnDate IS NULL AND lh.loanStatus IN (com.social.bookshare.domain.LoanHistory.LoanStatus.APPROVED, com.social.bookshare.domain.LoanHistory.LoanStatus.LOANED)"
			+ " AND lh.userBook.status IN (com.social.bookshare.domain.UserBook.Status.PENDING_LOAN,"
			+ "							   com.social.bookshare.domain.UserBook.Status.LOANED,"
			+ "                            com.social.bookshare.domain.UserBook.Status.PENDING_RETURN)")
    public Optional<User> findCurrentOccupant(@Param("userBookId") Long userBookId);
	
	@Query(value = "SELECT COUNT(lh) > 0 FROM LoanHistory lh"
			+ " WHERE lh.userBook.id = :userBookId"
			+ " AND lh.loanStatus = com.social.bookshare.domain.LoanHistory.LoanStatus.APPROVED"
			+ " AND lh.loaner.id = :loanerId"
			+ " AND lh.loanDate IS NULL")
	public boolean isLoanerApproved(@Param("userBookId") Long userBookId, @Param("loanerId") Long loanerId);
	
	@Query(value = "SELECT lh FROM LoanHistory lh"
			+ " WHERE lh.userBook.id = :userBookId"
			+ " AND lh.loanStatus = com.social.bookshare.domain.LoanHistory.LoanStatus.APPROVED"
			+ " AND lh.loaner.id = :loanerId"
			+ " AND lh.loanDate IS NULL")
	public Optional<LoanHistory> findLoanHistoryApproved(@Param("userBookId") Long userBookId, @Param("loanerId") Long loanerId);
    @Query("select lh from LoanHistory lh where lh.userBook.id=:userBookId and lh.loaner.id=:loanerId and lh.loanStatus=com.social.bookshare.domain.LoanHistory.LoanStatus.LOANED")
    Optional<LoanHistory> findCurrentLoan(@Param("userBookId") Long userBookId, @Param("loanerId") Long loanerId);
}
