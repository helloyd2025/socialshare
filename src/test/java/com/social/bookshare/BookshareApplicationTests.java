package com.social.bookshare;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.mockito.Answers;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import com.social.bookshare.domain.*;
import com.social.bookshare.repository.*;
import com.social.bookshare.utils.GeometryUtils;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class BookshareApplicationTests {

    // 외부 Redis 연결은 이 기동 테스트 범위에서 제외한다.
    @MockitoBean(name="redissonClient", answers = Answers.RETURNS_DEEP_STUBS)
    RedissonClient redissonClient;

    @Autowired EntityManager entityManager;
    @Autowired BookRepository books;
    @Autowired UserBookRepository userBooks;
    @Autowired LocationRepository locations;
    @Autowired GeometryUtils geometry;
    @Autowired org.springframework.context.ApplicationContext context;

	@Test
	void contextLoads() {
	}

    @Test
    void reissueFilterLimitsRequestsByIp() throws Exception {
        var filter = context.getBean(
                com.giffing.bucket4j.spring.boot.starter.filter.servlet.ServletRateLimitFilter.class);
        for (int i = 0; i < 11; i++) {
            var request = new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/v1/user/reissue");
            request.setRemoteAddr("192.0.2.11");
            var response = new org.springframework.mock.web.MockHttpServletResponse();
            filter.doFilter(request, response, new org.springframework.mock.web.MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(i < 10 ? 200 : 429);
        }
        var request = new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/v1/user/reissue");
        request.setRemoteAddr("192.0.2.12");
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        filter.doFilter(request, response, new org.springframework.mock.web.MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @Transactional
    void bookSearchAndOwnerQueriesMatchPersistedMappings() {
        User owner = User.builder().email("owner@example.test").name("owner")
                .password("test-only").role(User.Role.USER).encryptionSalt(new byte[16]).build();
        User other = User.builder().email("other@example.test").name("other")
                .password("test-only").role(User.Role.USER).encryptionSalt(new byte[16]).build();
        entityManager.persist(owner);
        entityManager.persist(other);
        Book book = Book.builder().isbn13("9781234567897").title("Search Fixture").volume((short) 1)
                .className(Book.Kdc.LITERATURE).author("Author").publisher("Publisher")
                .imageURL("https://example.test/book.png").build();
        entityManager.persist(book);
        Location location = Location.builder().user(owner).label("home").address("test-address")
                .location(geometry.createPoint(127, 37)).isActive(true).build();
        entityManager.persist(location);
        UserBook userBook = UserBook.builder().shareType(com.social.bookshare.domain.ShareType.RENT).loanPeriodDays(14).owner(owner).book(book).location(location)
                .status(UserBook.Status.AVAILABLE).build();
        entityManager.persist(userBook);
        entityManager.flush();
        entityManager.clear();

        var results = books.searchPrivateBooks(book.getIsbn13(), null, null, null, null, null);
        assertThat(results).hasSize(1);
        assertThat(results.getFirst().getClassName()).isEqualTo(Book.Kdc.LITERATURE);
        assertThat(results.getFirst().getImage()).isEqualTo(book.getImageURL());
        assertThat(books.searchPrivateBooksStrictly(book.getIsbn13(), null, null, null, null, null))
                .hasSize(1);
        assertThat(userBooks.findByOwner(owner)).extracting(UserBook::getId).containsExactly(userBook.getId());
        assertThat(userBooks.findByOwner(other)).isEmpty();
        assertThat(userBooks.findByOwnerAndStatus(owner, UserBook.Status.AVAILABLE)).hasSize(1);
        assertThat(locations.existsByUserIdAndAddress(owner.getId(), "test-address")).isTrue();
        assertThat(locations.existsByUserIdAndAddress(other.getId(), "test-address")).isFalse();
    }

}
