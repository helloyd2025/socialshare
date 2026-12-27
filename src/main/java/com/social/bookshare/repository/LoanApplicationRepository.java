package com.social.bookshare.repository;

import com.social.bookshare.domain.LoanApplication;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, Long> {
    @EntityGraph(attributePaths={"owner","applicant","userBook"})
    @Query("select a from LoanApplication a where (a.owner.id=:actor or a.applicant.id=:actor) and (:book is null or a.userBook.id=:book)")
    org.springframework.data.domain.Page<LoanApplication> findVisible(@Param("actor") Long actor,@Param("book") Long book,org.springframework.data.domain.Pageable page);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from LoanApplication a where a.id = :id")
    Optional<LoanApplication> findByIdForUpdate(@Param("id") Long id);

    List<LoanApplication> findByStatusAndExpiresAtLessThanEqual(LoanApplication.Status status, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from LoanApplication a where a.userBook.id=:bookId and a.status=com.social.bookshare.domain.LoanApplication.Status.REQUESTED order by a.id")
    List<LoanApplication> findPendingForUpdate(@Param("bookId") Long bookId);

    @Query("select distinct a.userBook.id from LoanApplication a where a.status=com.social.bookshare.domain.LoanApplication.Status.REQUESTED and a.expiresAt<=:now order by a.userBook.id")
    List<Long> findExpiredBookIds(@Param("now") Instant now, org.springframework.data.domain.Pageable page);
}
