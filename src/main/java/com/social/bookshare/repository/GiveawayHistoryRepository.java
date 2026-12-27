package com.social.bookshare.repository;

import java.util.*;
import com.social.bookshare.domain.GiveawayHistory;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface GiveawayHistoryRepository extends JpaRepository<GiveawayHistory,Long> {
    boolean existsByUserBookId(Long book);
    boolean existsByUserBookIdAndReceiverIdAndStatus(Long book,Long receiver,GiveawayHistory.Status status);
    @Query("select g.userBook.id from GiveawayHistory g where g.id=:id")
    Optional<Long> findUserBookId(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GiveawayHistory g where g.id=:id")
    Optional<GiveawayHistory> findByIdForUpdate(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GiveawayHistory g where g.userBook.id=:book and g.status=com.social.bookshare.domain.GiveawayHistory.Status.REQUESTED order by g.id")
    List<GiveawayHistory> findPendingForUpdate(@Param("book") Long book);
    @Query("select g from GiveawayHistory g where g.giver.id=:actor and g.userBook.id=:book")
    Page<GiveawayHistory> findGiverRequests(@Param("actor") Long actor,@Param("book") Long book,Pageable page);
    @Query("select g from GiveawayHistory g where (g.giver.id=:actor or g.receiver.id=:actor) and (:book is null or g.userBook.id=:book)")
    Page<GiveawayHistory> findVisible(@Param("actor") Long actor,@Param("book") Long book,Pageable page);
}
