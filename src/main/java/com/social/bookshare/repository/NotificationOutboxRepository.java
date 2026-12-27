package com.social.bookshare.repository;

import java.time.Instant;
import java.util.*;
import com.social.bookshare.domain.NotificationOutbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox,String> {
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from NotificationOutbox o where o.id=:id")
    Optional<NotificationOutbox> findForUpdate(@Param("id") String id);
    @Query("select o.id from NotificationOutbox o where o.status=com.social.bookshare.domain.NotificationOutbox.Status.PENDING and o.nextAttemptAt<=:now order by o.createdAt,o.id")
    List<String> findDueIds(@Param("now") Instant now,Pageable page);
}
