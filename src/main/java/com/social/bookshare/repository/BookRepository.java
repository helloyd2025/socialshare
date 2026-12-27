package com.social.bookshare.repository;

import java.util.List;
import java.util.Optional;

import org.locationtech.jts.geom.Point;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.social.bookshare.domain.Book;
import com.social.bookshare.domain.Book.Kdc;
import com.social.bookshare.dto.response.BookSearchResult;

public interface BookRepository extends JpaRepository<Book, Long> {

	public Optional<Book> findByIsbn13(String isbn);
	
	@Query(value = "SELECT DISTINCT new com.social.bookshare.dto.response.BookSearchResult("
			+ "b.title, b.volume, b.className, b.author, b.publisher, b.isbn13, b.imageURL, FALSE)"
			+ " FROM Book b"
			+ " WHERE b.isbn13 = :isbn13"
			+ "	OR ("
			+ "		(CAST(:title AS string) IS NULL OR LOWER(b.title) LIKE LOWER(CONCAT('%', CAST(:title AS string), '%')))"
			+ "		AND (:volume IS NULL OR b.volume = :volume)"
			+ "		AND (:className IS NULL OR b.className = :className)"
			+ " 	AND (CAST(:author AS string) IS NULL OR LOWER(b.author) LIKE LOWER(CONCAT('%', CAST(:author AS string), '%')))"
			+ " 	AND (CAST(:publisher AS string) IS NULL OR LOWER(b.publisher) LIKE LOWER(CONCAT('%', CAST(:publisher AS string), '%')))"
			+ "		AND (CAST(:title AS string) IS NOT NULL OR CAST(:author AS string) IS NOT NULL OR CAST(:publisher AS string) IS NOT NULL)"
			+ "	)"
			+ " ORDER BY b.title ASC")
	public List<BookSearchResult> searchPrivateBooks(
				@Param("isbn13") String isbn13,
				@Param("title") String title,
				@Param("volume") Short volume,
				@Param("className") Kdc className,
		        @Param("author") String author, 
		        @Param("publisher") String publisher
	        );
	
	@Query(value = "SELECT DISTINCT new com.social.bookshare.dto.response.BookSearchResult("
			+ "b.title, b.volume, b.className, b.author, b.publisher, b.isbn13, b.imageURL, FALSE)"
			+ " FROM Book b"
			+ " WHERE b.isbn13 = :isbn13"
			+ "	OR ("
			+ "		(CAST(:title AS string) IS NULL OR LOWER(b.title) = LOWER(CAST(:title AS string)))"
			+ "		AND (:volume IS NULL OR b.volume = :volume)"
			+ "		AND (:className IS NULL OR b.className = :className)"
			+ " 	AND (CAST(:author AS string) IS NULL OR LOWER(b.author) = LOWER(CAST(:author AS string)))"
			+ " 	AND (CAST(:publisher AS string) IS NULL OR LOWER(b.publisher) = LOWER(CAST(:publisher AS string)))"
			+ "		AND (CAST(:title AS string) IS NOT NULL OR CAST(:author AS string) IS NOT NULL OR CAST(:publisher AS string) IS NOT NULL)"
			+ "	)"
			+ " ORDER BY b.title ASC")
	public List<BookSearchResult> searchPrivateBooksStrictly(
				@Param("isbn13") String isbn13,
				@Param("title") String title,
				@Param("volume") Short volume,
				@Param("className") Kdc className,
		        @Param("author") String author, 
		        @Param("publisher") String publisher
	        );
	
	public interface BookLocationProjection {
		String getOwner();
        Long getUserBookId();
        String getShareType();
        Integer getLoanPeriodDays();
	    Double getDistance();
        String getHandoffVisibility(); String getHandoffLabel(); String getHandoffAddress();
        Double getHandoffLat(); Double getHandoffLon(); String getHandoffAvailability();
	}

	@Query(value = "SELECT us.name as owner,"
            + " ub.id as \"userBookId\", ub.share_type as \"shareType\", ub.loan_period_days as \"loanPeriodDays\","
            + " ub.handoff_visibility as \"handoffVisibility\", ub.handoff_label as \"handoffLabel\", ub.handoff_address as \"handoffAddress\","
            + " ub.handoff_lat as \"handoffLat\", ub.handoff_lon as \"handoffLon\", ub.handoff_availability as \"handoffAvailability\","
            + " FLOOR(ST_DistanceSphere(ST_SetSRID(ST_MakePoint(ub.handoff_lon,ub.handoff_lat),4326), :userPoint) / 1000.0) as distance"
			+ " FROM user_books ub JOIN books b ON ub.book_id = b.id"
			+ " JOIN users us ON ub.owner_id = us.id"
			+ " JOIN user_locations ul ON ub.location_id = ul.id"
			+ " WHERE b.isbn13 = :isbn13"
			+ " AND ub.status = 'AVAILABLE'"
			+ " AND ul.is_active IS TRUE"
            + " AND ub.handoff_visibility IS NOT NULL"
			+ " ORDER BY distance ASC, ub.id ASC"
			+ " LIMIT :pageSize", 
			nativeQuery = true)
	public List<BookLocationProjection> findPrivateBookLocationsWithDistance(
				@Param("isbn13") String isbn13, 
	            @Param("userPoint") Point userPoint,
	            @Param("pageSize") int pageSize
			);
}
