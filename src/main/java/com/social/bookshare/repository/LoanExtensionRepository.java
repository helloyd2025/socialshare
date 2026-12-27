package com.social.bookshare.repository;

import java.util.Optional;
import com.social.bookshare.domain.LoanExtension;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface LoanExtensionRepository extends JpaRepository<LoanExtension,Long> {
    boolean existsByLoanHistoryIdAndStatus(Long loanHistoryId,LoanExtension.Status status);
    Page<LoanExtension> findByLoanHistoryId(Long loanHistoryId,Pageable page);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from LoanExtension e where e.id=:id and e.loanHistory.id=:contract")
    Optional<LoanExtension> findForUpdate(@Param("id") Long id,@Param("contract") Long contract);
}
