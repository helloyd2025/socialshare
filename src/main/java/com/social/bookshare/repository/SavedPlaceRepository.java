package com.social.bookshare.repository;

import java.util.List;
import com.social.bookshare.domain.SavedPlace;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SavedPlaceRepository extends JpaRepository<SavedPlace,Long> {
    @org.springframework.data.jpa.repository.Query("select s from SavedPlace s where s.user.id=:userId order by s.id desc")
    List<SavedPlace> findByUserIdOrderByIdDesc(@org.springframework.data.repository.query.Param("userId") Long userId);
    @org.springframework.data.jpa.repository.Query("select s from SavedPlace s where s.storage.id=:id")
    java.util.Optional<SavedPlace> findByStorageId(@org.springframework.data.repository.query.Param("id") Long id);
}
