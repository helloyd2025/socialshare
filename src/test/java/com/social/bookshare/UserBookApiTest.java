package com.social.bookshare;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.social.bookshare.config.security.PrincipalDetails;
import com.social.bookshare.controller.api.UserBookController;
import com.social.bookshare.domain.*;
import com.social.bookshare.dto.request.BookRegisterRequest;
import com.social.bookshare.repository.UserBookRepository;
import com.social.bookshare.service.UserBookService;
import com.social.bookshare.utils.GeometryUtils;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.*;

@SpringBootTest
@Transactional
class UserBookApiTest {
    @MockitoBean(name="redissonClient", answers=Answers.RETURNS_DEEP_STUBS) RedissonClient redissonClient;
    @Autowired EntityManager entities;
    @Autowired UserBookService service;
    @Autowired com.social.bookshare.service.BookLocationBatchService locationBatches;
    @Autowired UserBookRepository copies;
    @Autowired GeometryUtils geometry;
    @Autowired com.social.bookshare.service.SavedPlaceService savedPlaceService;
    @Autowired org.springframework.web.context.WebApplicationContext webContext;
    @Autowired com.social.bookshare.config.security.JwtTokenProvider tokens;
    @Autowired com.social.bookshare.repository.LoanApplicationRepository applications;
    @Autowired com.social.bookshare.repository.LoanHistoryRepository histories;
    @Autowired com.social.bookshare.repository.LoanExtensionRepository extensionRows;
    @Autowired com.social.bookshare.repository.GiveawayHistoryRepository giveawayRows;
    User owner, other;
    Location home, foreignLocation;
    Book book;
    MockMvc mvc;

    @BeforeEach void setup() {
        owner = user("owner"); other = user("other");
        home = location(owner); foreignLocation = location(other);
        book = Book.builder().isbn13("9781234567897").title("Fixture").volume((short)1)
                .className(Book.Kdc.LITERATURE).author("Author").publisher("Publisher")
                .imageURL("https://example.test/image").build();
        entities.persist(book); entities.flush();
        PrincipalDetails principal = new PrincipalDetails(owner);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        mvc = MockMvcBuilders.standaloneSetup(new UserBookController(service),new com.social.bookshare.controller.api.BookLocationBatchController(locationBatches))
                .setControllerAdvice(new com.social.bookshare.controller.error.ApiExceptionHandler(new com.social.bookshare.controller.error.ApiErrors(java.time.Clock.systemUTC(),new tools.jackson.databind.ObjectMapper())))
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    public boolean supportsParameter(MethodParameter parameter) {
                        return parameter.getParameterType() == PrincipalDetails.class;
                    }
                    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                            NativeWebRequest request, WebDataBinderFactory factory) { return principal; }
                }).build();
    }
    @AfterEach void clearSecurity() { SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext(); }
    User user(String name) {
        User user = User.builder().email(name+"@example.test").name(name).password("test-only")
                .role(User.Role.USER).encryptionSalt(new byte[16]).build();
        entities.persist(user); return user;
    }
    Location location(User user) {
        Location location = Location.builder().user(user).label("home").address("fixture")
                .location(geometry.createPoint(127,37)).isActive(true).build();
        entities.persist(location); return location;
    }
    BookRegisterRequest requestRegistration(String type, String days) throws Exception {
        mvc.perform(post("/api/v1/user-books/register/request").contentType("application/json")
                .content("{\"isbn13\":\"9781234567897\",\"label\":\"home\",\"shareType\":\""+type+"\",\"loanPeriodDays\":"+days+"}"))
                .andExpect(status().isOk());
        var capture = ArgumentCaptor.forClass(BookRegisterRequest.class);
        verify(redissonClient.<BookRegisterRequest>getBucket("USER_BOOK:REGISTRATION:REQUEST:"+owner.getId()))
                .set(capture.capture(), any(java.time.Duration.class));
        when(redissonClient.<BookRegisterRequest>getBucket("USER_BOOK:REGISTRATION:REQUEST:"+owner.getId()).get())
                .thenReturn(capture.getValue());
        return capture.getValue();
    }
    @ParameterizedTest @ValueSource(ints={1,30})
    void registersRentThroughBothApiStepsAndIncludesPolicyInInventory(int days) throws Exception {
        requestRegistration("RENT", Integer.toString(days));
        mvc.perform(post("/api/v1/user-books/register/confirm").param("confirm","true"))
                .andExpect(status().isOk());
        var stored = copies.findByOwner(owner).getFirst();
        assertThat(stored.getLoanPeriodDays()).isEqualTo(days);
        mvc.perform(get("/api/v1/user-books/inventory"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].shareType").value("RENT"))
                .andExpect(jsonPath("$[0].loanPeriodDays").value(days));
    }
    @Test void registersGiveawayWithNullPeriod() throws Exception {
        requestRegistration("GIVEAWAY", "null");
        mvc.perform(post("/api/v1/user-books/register/confirm").param("confirm","true"))
                .andExpect(status().isOk());
        assertThat(copies.findByOwner(owner).getFirst().getShareType()).isEqualTo(ShareType.GIVEAWAY);
        assertThat(copies.findByOwner(owner).getFirst().getLoanPeriodDays()).isNull();
    }
    @Test void confirmationRevalidatesCachedPolicy() throws Exception {
        var request = requestRegistration("RENT", "14"); request.setLoanPeriodDays(null);
        mvc.perform(post("/api/v1/user-books/register/confirm").param("confirm","true"))
                .andExpect(status().isBadRequest());
        assertThat(copies.findByOwner(owner)).isEmpty();
    }
    @ParameterizedTest @ValueSource(strings={"null","0","31"})
    void invalidRentRegistrationIsRejectedBeforeSaving(String days) throws Exception {
        mvc.perform(post("/api/v1/user-books/register/request").contentType("application/json")
                .content("{\"shareType\":\"RENT\",\"loanPeriodDays\":"+days+"}"))
                .andExpect(status().isBadRequest());
        assertThat(copies.findByOwner(owner)).isEmpty();
    }
    UserBook copy(User user) {
        var copy = UserBook.builder().owner(user).location(user==owner?home:foreignLocation).book(book)
                .shareType(ShareType.RENT).loanPeriodDays(14).build();
        entities.persist(copy); entities.flush(); return copy;
    }
    String update(UserBook copy, Long locationId) {
        return "{\"id\":"+copy.getId()+",\"locationId\":"+locationId+",\"shareType\":\"GIVEAWAY\",\"loanPeriodDays\":null,\"status\":\"HIDDEN\"}";
    }
    @Test void ownerCanSwitchPolicyButForeignLocationAndForeignBookAreForbidden() throws Exception {
        var copy = copy(owner);
        mvc.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json")
                .content(update(copy, foreignLocation.getId()))).andExpect(status().isForbidden());
        var foreignCopy = copy(other);
        mvc.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json")
                .content(update(foreignCopy, home.getId()))).andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json")
                .content(update(copy, home.getId()))).andExpect(status().isNoContent());
        assertThat(copy.getShareType()).isEqualTo(ShareType.GIVEAWAY);
        assertThat(copy.getLoanPeriodDays()).isNull();
    }
    @Test void activeLoanCannotBeEdited() throws Exception {
        var copy = copy(owner); copy.approveLoan();
        mvc.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json")
                .content(update(copy, home.getId()))).andExpect(status().isConflict());
        assertThat(copy.getShareType()).isEqualTo(ShareType.RENT);
    }

    @Test void commonErrorContractCoversSecurityFrameworkAndValidation() throws Exception {
        clearForJwt(); var http=loanMvc();
        http.perform(get("/api/v1/loans").header("Authorization","Bearer invalid-token"))
                .andExpect(status().isUnauthorized()).andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("code").value("AUTHENTICATION_REQUIRED")).andExpect(header().exists("X-Request-Id"));
        http.perform(query(owner,"/api/v1/loan-applications/not-a-number"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("INVALID_REQUEST"));
        http.perform(query(owner,"/api/v1/nonexistent-resource"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("code").value("RESOURCE_NOT_FOUND"));
        http.perform(put("/api/v1/giveaways").header("Authorization","Bearer "+tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name())))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("code").value("METHOD_NOT_ALLOWED"));
        var contract=activeExtensionContract();
        http.perform(extensionPost(other,extensionUrl(contract)).contentType("application/json").content("{\"requestedDays\":0}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("fieldErrors[0].field").value("requestedDays"));
        http.perform(query(owner,"/api/v1/notifications/subscribe/"+other.getId()).accept("text/event-stream"))
                .andExpect(status().isForbidden()).andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("code").value("ACCESS_DENIED"));
    }
    @Test void exactLoanLocationRequiresApprovalAndIsRevokedAfterReturn() throws Exception {
        clearForJwt(); var http=loanMvc(); var copy=copy(owner); var stranger=user("stranger"); entities.flush();
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(owner,copy,"APPROVE_LOAN").param("loaner_id",other.getId().toString())).andExpect(status().isOk());
        var loan=histories.findLoanHistoryApproved(copy.getId(),other.getId()).orElseThrow(); String path="/api/v1/loans/"+loan.getId()+"/location";
        http.perform(query(other,path)).andExpect(status().isOk()).andExpect(jsonPath("revision").value(0)).andExpect(jsonPath("address").doesNotExist());
        agreeLoan(http,copy);
        http.perform(query(other,path)).andExpect(status().isOk()).andExpect(jsonPath("address").value("meeting-only")).andExpect(jsonPath("lon").value(127.5)).andExpect(jsonPath("lat").value(37.5));
        http.perform(query(stranger,path)).andExpect(status().isForbidden()).andExpect(jsonPath("code").value("ACCESS_DENIED"));
        http.perform(action(other,copy,"CONFIRM_LOAN")).andExpect(status().isOk());
        http.perform(action(other,copy,"REQUEST_RETURN")).andExpect(status().isOk());
        http.perform(query(other,path)).andExpect(status().isOk());
        http.perform(action(owner,copy,"CONFIRM_RETURN")).andExpect(status().isOk());
        http.perform(query(other,path)).andExpect(status().isForbidden());
        http.perform(query(owner,path)).andExpect(status().isForbidden());
        http.perform(query(owner,"/api/v1/locations/user/inventory")).andExpect(status().isOk()).andExpect(jsonPath("$[0].lon").value(127));
    }
    @Test void exactGiveawayLocationIsUnavailableBeforeApprovalAndAfterCompletion() throws Exception {
        clearForJwt(); var http=loanMvc(); var copy=giveawayBook(); requestGift(http,other,copy,foreignLocation);
        Long id=giveawayRows.findAll().getFirst().getId(); String path="/api/v1/giveaways/"+id;
        http.perform(query(other,path+"/location")).andExpect(status().isForbidden());
        http.perform(giftPost(owner,path+"/approve")).andExpect(status().isOk());
        http.perform(query(other,path+"/location")).andExpect(status().isOk()).andExpect(jsonPath("ownerId").value(owner.getId()));
        var stranger=user("stranger"); entities.flush();
        http.perform(query(stranger,path+"/location")).andExpect(status().isForbidden());
        agree(http,path);
        http.perform(giftPost(owner,path+"/delivery")).andExpect(status().isOk());
        http.perform(query(other,path+"/location")).andExpect(status().isOk());
        http.perform(giftPost(other,path+"/completion")).andExpect(status().isOk());
        http.perform(query(owner,path+"/location")).andExpect(status().isForbidden());
        http.perform(query(other,path+"/location")).andExpect(status().isForbidden());
        http.perform(query(other,"/api/v1/user-books/inventory")).andExpect(status().isOk()).andExpect(jsonPath("$[0].lon").value(127));
    }
    void agreeLoan(MockMvc http,UserBook copy) throws Exception {
        var row=histories.findLoanHistoryApproved(copy.getId(),other.getId()).orElseThrow();
        agree(http,"/api/v1/loans/"+row.getId());
    }
    void agree(MockMvc http,String path) throws Exception {
        http.perform(put(path+"/location").header("Authorization","Bearer "+tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name())).contentType("application/json")
            .content("{\"label\":\"Public pickup\",\"address\":\"meeting-only\",\"lat\":37.5,\"lon\":127.5,\"shareWithParticipant\":true}")).andExpect(status().isOk());
        http.perform(giftPost(other,path+"/location/confirm").contentType("application/json").content("{\"revision\":1}")).andExpect(status().isOk());
    }
    UserBook giveawayBook() { var copy=copy(owner); copy.changeSharingPolicy(ShareType.GIVEAWAY,null); entities.flush(); return copy; }
    String giveawayRequests(UserBook copy) { return "/api/v1/user-books/"+copy.getId()+"/giveaways/requests"; }
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder giftPost(User actor,String url) {
        return post(url).header("Authorization","Bearer "+tokens.createAccessToken(actor.getId(),actor.getEmail(),actor.getRole().name()));
    }
    void requestGift(MockMvc http,User actor,UserBook copy,Location location) throws Exception {
        http.perform(giftPost(actor,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+location.getId()+",\"comment\":\"Please\"}"))
                .andExpect(status().isCreated());
    }
    @Test void giveawayApiTransfersOwnershipAndPreservesPrivateHistoricalAccess() throws Exception {
        clearForJwt(); var copy=giveawayBook(); var http=loanMvc(); requestGift(http,other,copy,foreignLocation);
        Long id=giveawayRows.findAll().getFirst().getId(); String path="/api/v1/giveaways/"+id;
        http.perform(query(owner,giveawayRequests(copy))).andExpect(status().isOk()).andExpect(jsonPath("totalElements").value(1));
        http.perform(giftPost(other,path+"/completion")).andExpect(status().isConflict());
        http.perform(giftPost(owner,path+"/approve")).andExpect(status().isOk()).andExpect(jsonPath("status").value("APPROVED"));
        http.perform(giftPost(other,path+"/completion")).andExpect(status().isConflict());
        agree(http,path);
        http.perform(giftPost(owner,path+"/delivery")).andExpect(status().isOk());
        http.perform(giftPost(other,path+"/completion")).andExpect(status().isOk()).andExpect(jsonPath("status").value("COMPLETED"));
        http.perform(giftPost(other,path+"/completion")).andExpect(status().isConflict());
        http.perform(giftPost(other,path+"/cancel")).andExpect(status().isConflict());
        assertThat(copy.getOwnerId()).isEqualTo(other.getId()); assertThat(copy.getLocationId()).isEqualTo(foreignLocation.getId());
        assertThat(copy.getStatus()).isEqualTo(UserBook.Status.HIDDEN); assertThat(copy.getBook()).isSameAs(book);
        http.perform(query(owner,"/api/v1/user-books/inventory")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        http.perform(query(other,"/api/v1/user-books/inventory")).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(copy.getId()));
        http.perform(query(owner,path)).andExpect(status().isOk()).andExpect(jsonPath("giverId").value(owner.getId()));
        http.perform(query(other,path)).andExpect(status().isOk()).andExpect(jsonPath("receiverId").value(other.getId()));
        var third=user("third"); entities.flush();
        http.perform(query(third,path)).andExpect(status().isForbidden());
        http.perform(query(third,"/api/v1/giveaways")).andExpect(status().isOk()).andExpect(jsonPath("totalElements").value(0));
        http.perform(query(owner,giveawayRequests(copy))).andExpect(status().isForbidden());
        http.perform(query(other,giveawayRequests(copy))).andExpect(status().isOk()).andExpect(jsonPath("totalElements").value(0));
        http.perform(query(owner,"/api/v1/giveaways?size=101")).andExpect(status().isBadRequest());
    }
    @Test void giveawayApiEnforcesPrincipalAndLocationOwnershipForEveryAction() throws Exception {
        clearForJwt(); var copy=giveawayBook(); var http=loanMvc(); var third=user("third"); entities.flush();
        http.perform(giftPost(owner,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+home.getId()+"}")).andExpect(status().isForbidden());
        http.perform(giftPost(third,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+foreignLocation.getId()+",\"receiverId\":"+other.getId()+"}"))
                .andExpect(status().isForbidden());
        requestGift(http,other,copy,foreignLocation);
        Long id=giveawayRows.findAll().getFirst().getId(); String path="/api/v1/giveaways/"+id;
        for(String action:java.util.List.of("approve","reject","delivery")) {
            for(var actor:java.util.List.of(other,third))
                http.perform(giftPost(actor,path+"/"+action).param("giver_id",owner.getId().toString())).andExpect(status().isForbidden());
        }
        http.perform(giftPost(owner,path+"/cancel")).andExpect(status().isForbidden());
        http.perform(giftPost(third,path+"/cancel")).andExpect(status().isForbidden());
        http.perform(giftPost(owner,path+"/completion")).andExpect(status().isForbidden());
        http.perform(giftPost(third,path+"/completion")).andExpect(status().isForbidden());
        http.perform(query(other,giveawayRequests(copy))).andExpect(status().isForbidden());
        http.perform(giftPost(owner,path+"/unknown")).andExpect(status().isBadRequest());
        http.perform(giftPost(owner,"/api/v1/giveaways/9223372036854775807/approve")).andExpect(status().isNotFound());
        http.perform(giftPost(other,path+"/cancel")).andExpect(status().isOk());
        requestGift(http,other,copy,foreignLocation);
        Long second=giveawayRows.findAll().getLast().getId();
        http.perform(giftPost(owner,"/api/v1/giveaways/"+second+"/reject")).andExpect(status().isOk()).andExpect(jsonPath("status").value("REJECTED"));
    }
    @ParameterizedTest @ValueSource(booleans={true,false})
    void giveawayApprovalClosesOthersAndCancellationHidesWithoutRestoringRequests(boolean giverCancels) throws Exception {
        clearForJwt(); var copy=giveawayBook(); var http=loanMvc(); var third=user("third"); var thirdLocation=location(third); entities.flush();
        requestGift(http,other,copy,foreignLocation); Long first=giveawayRows.findAll().getFirst().getId();
        requestGift(http,third,copy,thirdLocation); Long second=giveawayRows.findAll().getLast().getId();
        http.perform(giftPost(owner,"/api/v1/giveaways/"+first+"/approve")).andExpect(status().isOk());
        http.perform(query(third,"/api/v1/giveaways/"+second)).andExpect(status().isOk()).andExpect(jsonPath("status").value("CLOSED"));
        http.perform(giftPost(owner,"/api/v1/giveaways/"+second+"/approve")).andExpect(status().isConflict());
        http.perform(giftPost(giverCancels?owner:other,"/api/v1/giveaways/"+first+"/cancel")).andExpect(status().isOk());
        assertThat(copy.getStatus()).isEqualTo(UserBook.Status.HIDDEN); assertThat(copy.getOwnerId()).isEqualTo(owner.getId());
        assertThat(giveawayRows.findById(second).orElseThrow().getStatus()).isEqualTo(GiveawayHistory.Status.CLOSED);
        http.perform(giftPost(other,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+foreignLocation.getId()+"}")).andExpect(status().isConflict());
        copy.updateUserBook(home,null,UserBook.Status.AVAILABLE);
        requestGift(http,third,copy,thirdLocation);
        assertThat(giveawayRows.findAll()).hasSize(3);
    }
    @Test void giveawayRejectsDuplicatesInvalidInputInactiveLocationAndWrongBookMode() throws Exception {
        clearForJwt(); var copy=giveawayBook(); var http=loanMvc();
        for(String body:java.util.List.of("{}","{\"receiverLocationId\":0}","{\"receiverLocationId\":null}","{\"receiverLocationId\":\"invalid\"}"))
            http.perform(giftPost(other,giveawayRequests(copy)).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        http.perform(giftPost(other,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+foreignLocation.getId()+",\"comment\":\""+"x".repeat(1001)+"\"}"))
                .andExpect(status().isBadRequest());
        http.perform(giftPost(other,giveawayRequests(copy)).contentType("application/json").content("{\"receiverLocationId\":9223372036854775807}"))
                .andExpect(status().isNotFound());
        foreignLocation.updateLocation(null,false);
        http.perform(giftPost(other,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+foreignLocation.getId()+"}")).andExpect(status().isConflict());
        foreignLocation.updateLocation(null,true); copy.changeSharingPolicy(ShareType.RENT,1);
        http.perform(giftPost(other,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+foreignLocation.getId()+"}")).andExpect(status().isConflict());
        copy.changeSharingPolicy(ShareType.GIVEAWAY,null); requestGift(http,other,copy,foreignLocation);
        http.perform(giftPost(other,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+foreignLocation.getId()+"}")).andExpect(status().isConflict());
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isConflict());
    }
    @Test void giveawayRequiresAuthenticationAndDoesNotGrantAdminTransactionPowers() throws Exception {
        clearForJwt(); var copy=giveawayBook(); var http=loanMvc();
        http.perform(post(giveawayRequests(copy)).contentType("application/json").content("{\"receiverLocationId\":1}")
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous())).andExpect(status().isUnauthorized());
        http.perform(get("/api/v1/giveaways").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous()))
                .andExpect(status().isUnauthorized());
        http.perform(post("/api/v1/giveaways/1/approve").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous()))
                .andExpect(status().isUnauthorized());
        var admin=User.builder().email("admin@example.test").name("admin").password("fixture").role(User.Role.ADMIN).encryptionSalt(new byte[16]).build();
        entities.persist(admin); entities.flush();
        http.perform(giftPost(admin,giveawayRequests(copy)).contentType("application/json")
                .content("{\"receiverLocationId\":"+foreignLocation.getId()+"}")).andExpect(status().isForbidden());
    }
    @Test void giveawayReferencedBooksAndLocationsCannotBeDeletedAndActiveSourceCannotBeEdited() throws Exception {
        clearForJwt(); var copy=giveawayBook(); var http=loanMvc(); requestGift(http,other,copy,foreignLocation);
        Long id=giveawayRows.findAll().getFirst().getId();
        http.perform(delete("/api/v1/user-books/inventory/"+copy.getId()+"/delete")
                .header("Authorization","Bearer "+tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name()))).andExpect(status().isConflict());
        http.perform(delete("/api/v1/locations/user/inventory/"+foreignLocation.getId()+"/delete")
                .header("Authorization","Bearer "+tokens.createAccessToken(other.getId(),other.getEmail(),other.getRole().name()))).andExpect(status().isConflict());
        http.perform(giftPost(owner,"/api/v1/giveaways/"+id+"/approve")).andExpect(status().isOk());
        http.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json").content(update(copy,home.getId()))
                .header("Authorization","Bearer "+tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name()))).andExpect(status().isConflict());
        http.perform(patch("/api/v1/locations/user/inventory/update").contentType("application/json")
                .content("{\"id\":"+home.getId()+",\"is_active\":false}")
                .header("Authorization","Bearer "+tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name()))).andExpect(status().isConflict());
    }

    LoanHistory activeExtensionContract() {
        var copy=copy(owner); copy.approveLoan(); copy.confirmLoan();
        var contract=LoanHistory.builder().approvedAt(java.time.Instant.now()).userBook(copy).loaner(other).build();
        contract.confirmLoan(java.time.Clock.systemUTC());
        return histories.saveAndFlush(contract);
    }
    String extensionUrl(LoanHistory contract) { return "/api/v1/loans/"+contract.getId()+"/extensions"; }
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder extensionPost(User actor,String url) {
        return post(url).header("Authorization","Bearer "+tokens.createAccessToken(actor.getId(),actor.getEmail(),actor.getRole().name()));
    }
    void clearForJwt() { SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext(); }
    @Test void extensionApiLifecyclePreservesInitialPeriodAndProvidesPagedHistory() throws Exception {
        clearForJwt(); var contract=activeExtensionContract(); var http=loanMvc(); String url=extensionUrl(contract);
        var due=contract.getDueDate();
        http.perform(extensionPost(other,url).contentType("application/json").content("{\"requestedDays\":1,\"comment\":\"Please\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("status").value("REQUESTED"));
        var first=extensionRows.findAll().getFirst();
        http.perform(extensionPost(other,url+"/"+first.getId()+"/cancel")).andExpect(status().isOk()).andExpect(jsonPath("status").value("CANCELED"));
        http.perform(extensionPost(other,url).contentType("application/json").content("{\"requestedDays\":14}"))
                .andExpect(status().isCreated());
        var second=extensionRows.findAll().getLast();
        http.perform(extensionPost(owner,url+"/"+second.getId()+"/reject")).andExpect(status().isOk());
        assertThat(contract.getDueDate()).isEqualTo(due); assertThat(contract.getExtensionCount()).isZero();
        http.perform(extensionPost(other,url).contentType("application/json").content("{\"requestedDays\":7}"))
                .andExpect(status().isCreated());
        var third=extensionRows.findAll().getLast();
        http.perform(extensionPost(owner,url+"/"+third.getId()+"/approve")).andExpect(status().isOk()).andExpect(jsonPath("status").value("APPROVED"));
        http.perform(extensionPost(owner,url+"/"+third.getId()+"/approve")).andExpect(status().isConflict());
        http.perform(extensionPost(other,url).contentType("application/json").content("{\"requestedDays\":1}"))
                .andExpect(status().isConflict());
        assertThat(contract.getDueDate()).isEqualTo(due.plus(java.time.Duration.ofDays(7)));
        assertThat(contract.getLoanDays()).isEqualTo(14); assertThat(contract.getExtensionCount()).isEqualTo(1);
        http.perform(query(owner,url+"?size=2")).andExpect(status().isOk()).andExpect(jsonPath("totalElements").value(3))
                .andExpect(jsonPath("items[0].id").value(third.getId()));
        http.perform(query(other,url)).andExpect(status().isOk());
        http.perform(query(owner,url+"?size=101")).andExpect(status().isBadRequest());
    }
    @Test void extensionApiEnforcesPrincipalRolesAndContractScope() throws Exception {
        clearForJwt(); var contract=activeExtensionContract(); var http=loanMvc(); String url=extensionUrl(contract);
        var stranger=user("stranger"); entities.flush();
        for(var actor:java.util.List.of(owner,stranger)) {
            http.perform(extensionPost(actor,url).param("loaner_id",other.getId().toString()).contentType("application/json")
                    .content("{\"requestedDays\":7}")).andExpect(status().isForbidden());
        }
        http.perform(extensionPost(other,url).contentType("application/json").content("{\"requestedDays\":7}"))
                .andExpect(status().isCreated());
        Long extension=extensionRows.findAll().getFirst().getId();
        for(String action:java.util.List.of("approve","reject")) {
            for(var actor:java.util.List.of(other,stranger))
                http.perform(extensionPost(actor,url+"/"+extension+"/"+action).param("owner_id",owner.getId().toString())).andExpect(status().isForbidden());
        }
        for(var actor:java.util.List.of(owner,stranger))
            http.perform(extensionPost(actor,url+"/"+extension+"/cancel")).andExpect(status().isForbidden());
        http.perform(query(stranger,url)).andExpect(status().isForbidden());
        var another=activeExtensionContract();
        http.perform(extensionPost(owner,extensionUrl(another)+"/"+extension+"/approve")).andExpect(status().isNotFound());
        http.perform(extensionPost(owner,url+"/9223372036854775807/approve")).andExpect(status().isNotFound());
        var admin=User.builder().email("admin@example.test").name("admin").password("fixture").role(User.Role.ADMIN).encryptionSalt(new byte[16]).build();
        entities.persist(admin); entities.flush();
        http.perform(extensionPost(admin,url).contentType("application/json").content("{\"requestedDays\":7}"))
                .andExpect(status().isForbidden());
    }
    @ParameterizedTest @ValueSource(strings={"{}","{\"requestedDays\":null}","{\"requestedDays\":0}","{\"requestedDays\":15}","{\"requestedDays\":\"invalid\"}"})
    void extensionApiRejectsInvalidBodies(String body) throws Exception {
        clearForJwt(); var contract=activeExtensionContract();
        loanMvc().perform(extensionPost(other,extensionUrl(contract)).contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
        assertThat(extensionRows.findAll()).isEmpty();
    }
    @Test void extensionApiRequiresAuthenticationAndRejectsInvalidStateAndActions() throws Exception {
        clearForJwt(); var contract=activeExtensionContract(); var http=loanMvc(); String url=extensionUrl(contract);
        http.perform(post(url).contentType("application/json").content("{\"requestedDays\":7}")
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous()))
                .andExpect(status().isUnauthorized());
        http.perform(get(url).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous()))
                .andExpect(status().isUnauthorized());
        http.perform(post(url+"/1/approve").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous()))
                .andExpect(status().isUnauthorized());
        http.perform(extensionPost(other,url).contentType("application/json").content("{\"requestedDays\":7}"))
                .andExpect(status().isCreated());
        http.perform(extensionPost(other,url).contentType("application/json").content("{\"requestedDays\":7}"))
                .andExpect(status().isConflict());
        Long extension=extensionRows.findAll().getFirst().getId();
        http.perform(extensionPost(owner,url+"/"+extension+"/unknown")).andExpect(status().isBadRequest());
        contract.getUserBook().requestReturn();
        http.perform(extensionPost(owner,url+"/"+extension+"/approve")).andExpect(status().isConflict());
        contract.getUserBook().cancelReturnRequest();
        var old=java.time.Instant.now().minus(java.time.Duration.ofDays(15));
        var copy=copy(owner); copy.approveLoan(); copy.confirmLoan();
        var expired=LoanHistory.builder().approvedAt(old).userBook(copy).loaner(other).build();
        expired.confirmLoan(java.time.Clock.fixed(old,java.time.ZoneOffset.UTC)); histories.saveAndFlush(expired);
        http.perform(extensionPost(other,extensionUrl(expired)).contentType("application/json").content("{\"requestedDays\":7}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("LOAN_EXTENSION_DEADLINE_PASSED"));
    }

    MockMvc loanMvc() {
        return MockMvcBuilders.webAppContextSetup(webContext)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
    }
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder action(User actor,UserBook copy,String action) {
        return post("/api/v1/books/"+copy.getId()+"/loan/"+action)
                .header("Authorization","Bearer "+tokens.createAccessToken(actor.getId(),actor.getEmail(),actor.getRole().name()));
    }
    @Test void loanApiRequiresAuthenticationAndRejectsClientPeriod() throws Exception {
        SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        var copy=copy(owner); var http=loanMvc();
        http.perform(post("/api/v1/books/"+copy.getId()+"/loan/REQUEST_LOAN")
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous()))
                .andExpect(status().isUnauthorized());
        http.perform(action(other,copy,"REQUEST_LOAN").param("loanDays","7"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("LOAN_PERIOD_NOT_ACCEPTED"));
        http.perform(action(other,copy,"UNKNOWN")).andExpect(status().isBadRequest());
        assertThat(applications.findAll()).isEmpty();
    }
    @Test void requestApprovalConfirmationAndReturnUseAuthenticatedActors() throws Exception {
        SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        var copy=copy(owner); var http=loanMvc();
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(owner,copy,"APPROVE_LOAN").param("loaner_id",other.getId().toString())).andExpect(status().isOk());
        agreeLoan(http,copy);
        http.perform(action(other,copy,"CONFIRM_LOAN")).andExpect(status().isOk());
        assertThat(histories.findCurrentLoan(copy.getId(),other.getId()).orElseThrow().getLoanDays()).isEqualTo(14);
        http.perform(action(owner,copy,"REQUEST_RETURN").param("loaner_id",other.getId().toString())).andExpect(status().isForbidden());
        http.perform(action(other,copy,"REQUEST_RETURN")).andExpect(status().isOk());
        http.perform(action(other,copy,"CANCEL_RETURN")).andExpect(status().isOk());
        http.perform(action(other,copy,"REQUEST_RETURN")).andExpect(status().isOk());
        http.perform(action(other,copy,"CONFIRM_RETURN")).andExpect(status().isForbidden());
        http.perform(action(owner,copy,"CONFIRM_RETURN")).andExpect(status().isOk());
        assertThat(copy.getStatus()).isEqualTo(UserBook.Status.AVAILABLE);
        assertThat(histories.findCurrentLoan(copy.getId(),other.getId())).isEmpty();
    }
    @Test void forgedActorIdsCannotApproveOrCancelSomeoneElsesApplication() throws Exception {
        SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        User third=user("third"); entities.flush();
        var copy=copy(owner); var http=loanMvc();
        http.perform(action(other,copy,"REQUEST_LOAN").param("owner_id",third.getId().toString())).andExpect(status().isOk());
        http.perform(action(third,copy,"APPROVE_LOAN").param("owner_id",owner.getId().toString())
                .param("loaner_id",other.getId().toString())).andExpect(status().isForbidden());
        http.perform(action(third,copy,"CANCEL_LOAN").param("loaner_id",other.getId().toString()))
                .andExpect(status().isForbidden());
        http.perform(action(owner,copy,"REQUEST_LOAN")).andExpect(status().isForbidden());
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isConflict());
        assertThat(applications.findAll()).hasSize(1);
        assertThat(applications.findAll().getFirst().getStatus()).isEqualTo(LoanApplication.Status.REQUESTED);
    }
    @Test void cancellationRejectionAndVoidPreserveApplicationAndContractHistory() throws Exception {
        SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        var copy=copy(owner); var http=loanMvc();
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(other,copy,"CANCEL_LOAN")).andExpect(status().isOk());
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(owner,copy,"REJECT_LOAN").param("loaner_id",other.getId().toString())).andExpect(status().isOk());
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(owner,copy,"APPROVE_LOAN").param("loaner_id",other.getId().toString())).andExpect(status().isOk());
        http.perform(action(owner,copy,"VOID_LOAN")).andExpect(status().isOk());
        assertThat(applications.findAll()).hasSize(3);
        assertThat(histories.findAll()).hasSize(3);
        assertThat(copy.getStatus()).isEqualTo(UserBook.Status.AVAILABLE);
    }
    @Test void giveawayAndHiddenBooksDoNotAcceptLoanApplications() throws Exception {
        SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        var copy=copy(owner); var http=loanMvc();
        copy.changeSharingPolicy(ShareType.GIVEAWAY,null);
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isConflict());
        copy.changeSharingPolicy(ShareType.RENT,14);
        copy.updateUserBook(home,null,UserBook.Status.HIDDEN);
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isConflict());
        assertThat(applications.findAll()).isEmpty();
    }
    @Test void authenticatedUserCannotSubscribeToSomeoneElsesLoanNotifications() throws Exception {
        SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        loanMvc().perform(get("/api/v1/notifications/subscribe/"+other.getId())
                .header("Authorization","Bearer "+tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name())))
                .andExpect(status().isForbidden());
    }
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder query(User actor,String path) {
        return get(path).header("Authorization","Bearer "+tokens.createAccessToken(actor.getId(),actor.getEmail(),actor.getRole().name()));
    }
    @Test void applicationListsAndDetailsAreRestrictedToPartiesAndPaginated() throws Exception {
        SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        var third=user("third"); entities.flush(); var copy=copy(owner); var http=loanMvc();
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(third,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        var first=applications.findAll().stream().filter(a->a.getApplicant().getId().equals(other.getId())).findFirst().orElseThrow();
        http.perform(query(owner,"/api/v1/loan-applications").param("size","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.totalPages").value(2));
        http.perform(query(other,"/api/v1/loan-applications"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].applicantId").value(other.getId()));
        http.perform(query(other,"/api/v1/loan-applications/"+first.getId())).andExpect(status().isOk());
        http.perform(query(third,"/api/v1/loan-applications/"+first.getId())).andExpect(status().isForbidden());
        http.perform(query(owner,"/api/v1/loan-applications/999999999")).andExpect(status().isNotFound());
        http.perform(query(owner,"/api/v1/loan-applications").param("size","101")).andExpect(status().isBadRequest());
        http.perform(query(owner,"/api/v1/loans").param("page","-1")).andExpect(status().isBadRequest());
    }
    @Test void contractQueriesExposeDatesOnlyToContractParties() throws Exception {
        SecurityContextHolder.clearContext(); org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        var third=user("third"); entities.flush(); var copy=copy(owner); var http=loanMvc();
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(owner,copy,"APPROVE_LOAN").param("loaner_id",other.getId().toString())).andExpect(status().isOk());
        agreeLoan(http,copy);
        http.perform(action(other,copy,"CONFIRM_LOAN")).andExpect(status().isOk());
        var contract=histories.findCurrentLoan(copy.getId(),other.getId()).orElseThrow();
        http.perform(query(other,"/api/v1/loans/"+contract.getId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.loanDays").value(14))
                .andExpect(jsonPath("$.dueDate").isNotEmpty()).andExpect(jsonPath("$.ownerId").value(owner.getId()));
        http.perform(query(owner,"/api/v1/loans").param("userBookId",copy.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        http.perform(query(third,"/api/v1/loans"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        http.perform(query(third,"/api/v1/loans/"+contract.getId())).andExpect(status().isForbidden());
        http.perform(query(owner,"/api/v1/loans/999999999")).andExpect(status().isNotFound());
        http.perform(get("/api/v1/loans").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest @ValueSource(booleans={true,false}) void meetingConsentRevisionAndCancellationAreEnforcedByServer(boolean cancelByOwner) throws Exception {
        clearForJwt(); var http=loanMvc(); var copy=copy(owner);
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(owner,copy,"APPROVE_LOAN").param("loaner_id",other.getId().toString())).andExpect(status().isOk());
        var row=histories.findLoanHistoryApproved(copy.getId(),other.getId()).orElseThrow();
        String path="/api/v1/loans/"+row.getId();
        http.perform(query(other,path+"/location")).andExpect(status().isOk()).andExpect(jsonPath("address").doesNotExist());
        http.perform(action(other,copy,"CONFIRM_LOAN")).andExpect(status().isConflict());
        String proposal="{\"label\":\"station\",\"address\":\"public-only\",\"lat\":37.5,\"lon\":127.5,\"shareWithParticipant\":true}";
        String ownerToken=tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name());
        String otherToken=tokens.createAccessToken(other.getId(),other.getEmail(),other.getRole().name());
        http.perform(put(path+"/location").header("Authorization","Bearer "+otherToken).contentType("application/json").content(proposal)).andExpect(status().isForbidden());
        http.perform(put(path+"/location").header("Authorization","Bearer "+ownerToken).contentType("application/json").content(proposal.replace("true","false"))).andExpect(status().isBadRequest());
        agree(http,path);
        http.perform(put(path+"/location").header("Authorization","Bearer "+ownerToken).contentType("application/json").content(proposal)).andExpect(status().isOk()).andExpect(jsonPath("revision").value(2)).andExpect(jsonPath("confirmed").value(false));
        http.perform(giftPost(other,path+"/location/confirm").contentType("application/json").content("{\"revision\":1}")).andExpect(status().isConflict());
        http.perform(action(other,copy,"CONFIRM_LOAN")).andExpect(status().isConflict());
        http.perform(giftPost(cancelByOwner?owner:other,path+"/cancel")).andExpect(status().isNoContent());
        assertThat(row.getLoanStatus()).isEqualTo(LoanHistory.LoanStatus.CANCELED); assertThat(copy.getStatus()).isEqualTo(UserBook.Status.AVAILABLE);
        http.perform(query(other,path+"/location")).andExpect(status().isForbidden());
    }
    @Test void privateHandoffPolicySeparatesExactSourceFromAreaDisclosure() throws Exception {
        var copy=copy(owner);
        mvc.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json")
            .content("{\"id\":"+copy.getId()+",\"shareType\":\"RENT\",\"loanPeriodDays\":14,\"handoffPlace\":{\"visibility\":\"AREA\",\"label\":\"수령 지역\",\"address\":\"do-not-disclose\",\"lat\":37.561234,\"lon\":126.981234}}"))
            .andExpect(status().isNoContent());
        assertThat(copy.getLocation()).isSameAs(home); assertThat(copy.getHandoffPlace().getAddress()).isNull();
        assertThat(copy.getHandoffPlace().getLat()).isNotEqualTo(37.561234);
        assertThat(copy.getHandoffSource().getPlace().getAddress()).isEqualTo("do-not-disclose");
        assertThat(copy.getHandoffSource().getPlace().getLat()).isEqualTo(37.561234);
        mvc.perform(get("/api/v1/user-books/inventory")).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].handoffSourcePlace.address").value("do-not-disclose"))
            .andExpect(jsonPath("$[0].handoffPlace.address").doesNotExist());
    }

    @Test void booksSharingAnExactSourceKeepIndependentDisclosureAfterSourceEdit() throws Exception {
        var precise=copy(owner); var coarse=copy(owner);
        var copiesToEdit=java.util.List.of(precise,coarse);
        String source="{\"visibility\":\"%s\",\"label\":\"region\",\"address\":\"private shared source\",\"lat\":37.561234,\"lon\":126.981234}";
        for(int i=0;i<2;i++) {
            String body="{\"id\":"+copiesToEdit.get(i).getId()+",\"shareType\":\"RENT\",\"loanPeriodDays\":14,\"handoffPlace\":"+source.formatted(i==0?"PUBLIC":"AREA")+"}";
            mvc.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json").content(body)).andExpect(status().isNoContent());
        }
        Long sourceId=precise.getHandoffSource().getId();
        assertThat(coarse.getHandoffSource().getId()).isEqualTo(sourceId);
        var coarseSnapshot=coarse.getHandoffPlace();
        savedPlaceService.update(owner.getId(),sourceId,HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"moved source","moved private source",37.611234,127.011234,null));
        assertThat(precise.getHandoffPlace().getVisibility()).isEqualTo(HandoffPlace.Visibility.PUBLIC);
        assertThat(precise.getHandoffPlace().getAddress()).isEqualTo("private shared source");
        assertThat(coarse.getHandoffPlace()).isSameAs(coarseSnapshot);
        assertThat(coarse.getHandoffPlace().getAddress()).isNull();
        assertThat(coarse.getHandoffSource().getPlace().getAddress()).isEqualTo("moved private source");
        mvc.perform(get("/api/v1/user-books/inventory")).andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == "+coarse.getId()+")].handoffSourcePlaceId").value(org.hamcrest.Matchers.contains(sourceId.intValue())));
        String changed="{\"id\":"+precise.getId()+",\"shareType\":\"RENT\",\"loanPeriodDays\":14,\"handoffPlace\":{\"visibility\":\"AREA\",\"label\":\"new region\",\"address\":\"moved private source\",\"lat\":37.611234,\"lon\":127.011234}}";
        mvc.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json").content(changed)).andExpect(status().isNoContent());
        assertThat(precise.getHandoffSource().getId()).isEqualTo(sourceId);
        assertThat(coarse.getHandoffPlace()).isSameAs(coarseSnapshot);
    }

    @Test void giveawayDeliveryRequiresConfirmedMeetingAndRevokesLocationAfterTransfer() throws Exception {
        clearForJwt(); var http=loanMvc(); var copy=giveawayBook(); requestGift(http,other,copy,foreignLocation);
        Long id=giveawayRows.findAll().getFirst().getId(); String path="/api/v1/giveaways/"+id;
        http.perform(giftPost(owner,path+"/approve")).andExpect(status().isOk());
        http.perform(giftPost(owner,path+"/delivery")).andExpect(status().isConflict());
        agree(http,path);
        http.perform(giftPost(owner,path+"/delivery")).andExpect(status().isOk());
        http.perform(giftPost(other,path+"/cancel")).andExpect(status().isConflict());
        http.perform(giftPost(other,path+"/completion")).andExpect(status().isOk());
        http.perform(query(owner,path+"/location")).andExpect(status().isForbidden());
        assertThat(copy.getHandoffPlace()).isNull();
    }

    @Test void savedPlacesArePrivateDeduplicatedEditableAndExact() throws Exception {
        savedPlaceService.remember(owner.getId(),HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"area","private-address",37.561234,126.981234,null));
        clearForJwt(); var http=loanMvc(); String root="/api/v1/saved-places";
        String body="{\"visibility\":\"PUBLIC\",\"label\":\"area\",\"address\":\"private-address\",\"lat\":37.561234,\"lon\":126.981234}";
        var result=http.perform(giftPost(owner,root).contentType("application/json").content(body)).andExpect(status().isOk())
            .andExpect(jsonPath("place.address").value("private-address")).andReturn();
        Long id=new tools.jackson.databind.ObjectMapper().readTree(result.getResponse().getContentAsString()).path("id").asLong();
        http.perform(giftPost(owner,root).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("id").value(id));
        http.perform(query(owner,root)).andExpect(jsonPath("$.length()").value(1));
        http.perform(query(other,root)).andExpect(jsonPath("$.length()").value(0));
        String token=tokens.createAccessToken(other.getId(),other.getEmail(),other.getRole().name());
        http.perform(patch(root+"/"+id).header("Authorization","Bearer "+token).contentType("application/json").content(body)).andExpect(status().isForbidden());
        http.perform(delete(root+"/"+id).header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
        token=tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name());
        String exact="{\"visibility\":\"PUBLIC\",\"label\":\"station\",\"address\":\"new-address\",\"lat\":38.5,\"lon\":128.5}";
        http.perform(patch(root+"/"+id).header("Authorization","Bearer "+token).contentType("application/json").content(exact)).andExpect(status().isOk()).andExpect(jsonPath("place.lat").value(38.5));
        http.perform(delete(root+"/"+id).header("Authorization","Bearer "+token)).andExpect(status().isNoContent());
        http.perform(query(owner,root)).andExpect(jsonPath("$.length()").value(0));
    }
    @Test void savingBookAlsoSavesReusableHandoffWithoutChangingStorage() throws Exception {
        var copy=copy(owner);
        String body="{\"id\":"+copy.getId()+",\"shareType\":\"RENT\",\"loanPeriodDays\":14,\"handoffPlace\":{\"visibility\":\"PUBLIC\",\"label\":\"station\",\"address\":\"station-only\",\"lat\":38.5,\"lon\":128.5}}";
        for(int i=0;i<2;i++) mvc.perform(patch("/api/v1/user-books/inventory/update").contentType("application/json").content(body)).andExpect(status().isNoContent());
        var saved=entities.createQuery("select s from SavedPlace s where s.user.id=:id",SavedPlace.class).setParameter("id",owner.getId()).getResultList();
        assertThat(saved).hasSize(1); assertThat(saved.getFirst().getPlace().getAddress()).isEqualTo("station-only");
        assertThat(copy.getLocation()).isSameAs(home); assertThat(home.getAddress()).isEqualTo("fixture");
    }
    @Test void storageLocationCoordinatesCanBeUpdatedButNotByAnotherUserOrWhileOccupied() throws Exception {
        clearForJwt(); var http=loanMvc(); String path="/api/v1/locations/user/inventory/update";
        String body="{\"id\":"+home.getId()+",\"label\":\"moved\",\"address\":\"new-storage\",\"user_lat\":38.5,\"user_lon\":128.5,\"is_active\":true}";
        String otherToken=tokens.createAccessToken(other.getId(),other.getEmail(),other.getRole().name());
        http.perform(patch(path).header("Authorization","Bearer "+otherToken).contentType("application/json").content(body)).andExpect(status().isForbidden());
        String token=tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name());
        http.perform(patch(path).header("Authorization","Bearer "+token).contentType("application/json").content(body)).andExpect(status().isNoContent());
        assertThat(home.getAddress()).isEqualTo("new-storage"); assertThat(home.getLocation().getY()).isEqualTo(38.5);
        http.perform(patch(path).header("Authorization","Bearer "+token).contentType("application/json").content(body.replace("38.5","98.5"))).andExpect(status().isBadRequest());
        var copy=copy(owner);
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(owner,copy,"APPROVE_LOAN").param("loaner_id",other.getId().toString())).andExpect(status().isOk());
        http.perform(patch(path).header("Authorization","Bearer "+token).contentType("application/json").content(body)).andExpect(status().isConflict());
    }

    @Test void unifiedCatalogKeepsStorageIdsAndMakesPrecisePlacesReusable() throws Exception {
        var copy=copy(owner); clearForJwt(); var http=loanMvc(); String root="/api/v1/my-places";
        var listed=http.perform(query(owner,root)).andExpect(status().isOk()).andExpect(jsonPath("$[0].storageLocationId").value(home.getId())).andExpect(jsonPath("$[0].storedBookCount").value(1)).andReturn();
        assertThat(copies.findById(copy.getId()).orElseThrow().getLocationId()).isEqualTo(home.getId());
        String payload="{\"active\":true,\"place\":{\"visibility\":\"PUBLIC\",\"label\":\"station\",\"address\":\"station-only\",\"lat\":37.5,\"lon\":127.5}}";
        var created=http.perform(giftPost(owner,root).contentType("application/json").content(payload)).andExpect(status().isOk()).andReturn();
        Long id=new tools.jackson.databind.ObjectMapper().readTree(created.getResponse().getContentAsString()).path("id").asLong();
        http.perform(giftPost(owner,root).contentType("application/json").content(payload.replace("station\"","other name\""))).andExpect(status().isOk()).andExpect(jsonPath("id").value(id)).andExpect(jsonPath("place.label").value("station"));
        var resolved=http.perform(giftPost(owner,root+"/"+id+"/storage")).andExpect(status().isOk()).andReturn();
        Long storage=new tools.jackson.databind.ObjectMapper().readTree(resolved.getResponse().getContentAsString()).path("id").asLong();
        http.perform(giftPost(owner,root+"/"+id+"/storage")).andExpect(jsonPath("id").value(storage));
        String token=tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name());
        String bookPatch="{\"id\":"+copy.getId()+",\"locationId\":"+storage+",\"shareType\":\"RENT\",\"loanPeriodDays\":14,\"handoffPlace\":{\"visibility\":\"PUBLIC\",\"label\":\"public station\",\"address\":\"station-only\",\"lat\":37.5,\"lon\":127.5}}";
        http.perform(patch("/api/v1/user-books/inventory/update").header("Authorization","Bearer "+token).contentType("application/json").content(bookPatch)).andExpect(status().isNoContent());
        http.perform(delete(root+"/"+id).header("Authorization","Bearer "+token)).andExpect(status().isConflict());
        String moved=payload.replace("37.5","38.5").replace("station-only","moved address");
        http.perform(patch(root+"/"+id).header("Authorization","Bearer "+token).contentType("application/json").content(moved)).andExpect(status().isOk()).andExpect(jsonPath("storedBookCount").value(1));
        assertThat(copy.getLocationId()).isEqualTo(storage); assertThat(copy.getLocation().getLocation().getY()).isEqualTo(38.5);
        assertThat(copy.getHandoffPlace().getLat()).isEqualTo(37.5); // Existing public snapshot is unchanged.
        http.perform(action(other,copy,"REQUEST_LOAN")).andExpect(status().isOk());
        http.perform(action(owner,copy,"APPROVE_LOAN").param("loaner_id",other.getId().toString())).andExpect(status().isOk());
        http.perform(patch(root+"/"+id).header("Authorization","Bearer "+token).contentType("application/json").content(moved)).andExpect(status().isConflict());
    }
    @Test void personalLocationsRejectCoarseRegistrationAndRepairLegacyRows() throws Exception {
        var legacy=entities.merge(new SavedPlace(owner,HandoffPlace.of(HandoffPlace.Visibility.AREA,"legacy region",null,37.561234,126.981234,null)));
        legacy.setActive(false); entities.flush();
        Long id=legacy.getId(); clearForJwt(); var http=loanMvc(); String root="/api/v1/my-places";
        String coarse="{\"active\":true,\"place\":{\"visibility\":\"AREA\",\"label\":\"region\",\"lat\":37.561234,\"lon\":126.981234}}";
        http.perform(giftPost(owner,root).contentType("application/json").content(coarse)).andExpect(status().isBadRequest());
        http.perform(giftPost(owner,"/api/v1/saved-places").contentType("application/json").content("{\"visibility\":\"AREA\",\"label\":\"region\",\"lat\":37.56,\"lon\":126.98}")).andExpect(status().isBadRequest());
        http.perform(query(owner,root)).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == "+id+")].requiresExactLocation").value(org.hamcrest.Matchers.contains(true)));
        http.perform(giftPost(owner,root+"/"+id+"/storage")).andExpect(status().isConflict());
        String otherToken=tokens.createAccessToken(other.getId(),other.getEmail(),other.getRole().name());
        http.perform(patch(root+"/"+id).header("Authorization","Bearer "+otherToken).contentType("application/json").content(coarse)).andExpect(status().isForbidden());
        http.perform(delete(root+"/"+id).header("Authorization","Bearer "+otherToken)).andExpect(status().isForbidden());
        String token=tokens.createAccessToken(owner.getId(),owner.getEmail(),owner.getRole().name());
        String exact="{\"active\":true,\"place\":{\"visibility\":\"PUBLIC\",\"label\":\"repaired\",\"address\":\"exact address\",\"lat\":37.561234,\"lon\":126.981234}}";
        http.perform(patch(root+"/"+id).header("Authorization","Bearer "+token).contentType("application/json").content(exact))
            .andExpect(status().isOk()).andExpect(jsonPath("requiresExactLocation").value(false)).andExpect(jsonPath("place.lat").value(37.561234));
        http.perform(patch(root+"/"+id).header("Authorization","Bearer "+token).contentType("application/json").content(coarse)).andExpect(status().isBadRequest());
        http.perform(giftPost(owner,root+"/"+id+"/storage")).andExpect(status().isOk());
    }

    SavedPlace batchTarget(User user) {
        Long id=savedPlaceService.remember(user.getId(),HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"new station","new exact address",38.611234,128.011234,null)).id();
        return entities.find(SavedPlace.class,id);
    }
    String batchBody(java.util.List<UserBook> books,SavedPlace target,String mode,boolean consent,String region) throws Exception {
        entities.flush();
        var expected=books.stream().map(b -> java.util.Map.of("id",b.getId(),"updatedAt",b.getUpdatedAt().toString())).toList();
        var p=target.getPlace();
        return new tools.jackson.databind.ObjectMapper().writeValueAsString(java.util.Map.of("books",expected,"targetPlaceId",target.getId(),"mode",mode,"confirmExactDisclosure",consent,"areaLabel",region,"expectedTarget",java.util.Map.of("visibility","PUBLIC","label",p.getLabel(),"address",p.getAddress(),"lat",p.getLat(),"lon",p.getLon())));
    }
    @Test void bulkStorageMoveChangesOnlySelectedBooksAndKeepsTheirPublicSettings() throws Exception {
        var a=copy(owner);var b=copy(owner);var untouched=copy(owner);var target=batchTarget(owner);
        a.changeHandoffPlace(HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"old station","old public",37.5,127.5,null));
        b.changeHandoffPlace(HandoffPlace.of(HandoffPlace.Visibility.AREA,"old region",null,37.5,127.5,null));
        var publicA=a.getHandoffPlace();var publicB=b.getHandoffPlace();
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a,b),target,"STORAGE",false,"")))
            .andExpect(status().isOk()).andExpect(jsonPath("changedBooks").value(2));
        assertThat(a.getLocationId()).isEqualTo(target.getStorage().getId());assertThat(b.getLocationId()).isEqualTo(a.getLocationId());
        assertThat(untouched.getLocationId()).isEqualTo(home.getId());
        assertThat(a.getHandoffPlace()).isSameAs(publicA);assertThat(b.getHandoffPlace()).isSameAs(publicB);
        assertThat(a.getShareType()).isEqualTo(ShareType.RENT);
    }
    @Test void bulkBothMoveRetainsPerBookScopesAndNeverPublishesAnUnsetBook() throws Exception {
        var a=copy(owner);var b=copy(owner);var unset=copy(owner);var target=batchTarget(owner);
        a.changeHandoffPlace(HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"old station","old public",37.5,127.5,"old note"));
        b.changeHandoffPlace(HandoffPlace.of(HandoffPlace.Visibility.AREA,"old region",null,37.5,127.5,"area note"));
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a,b,unset),target,"BOTH",true,"new broad region"))).andExpect(status().isOk());
        for(var book:java.util.List.of(a,b,unset)) {assertThat(book.getHandoffSource().getId()).isEqualTo(target.getId());assertThat(book.getLocationId()).isEqualTo(target.getStorage().getId());}
        assertThat(a.getHandoffPlace().getVisibility()).isEqualTo(HandoffPlace.Visibility.PUBLIC);assertThat(a.getHandoffPlace().getAddress()).isEqualTo("new exact address");
        assertThat(b.getHandoffPlace().getVisibility()).isEqualTo(HandoffPlace.Visibility.AREA);assertThat(b.getHandoffPlace().getLabel()).isEqualTo("new broad region");assertThat(b.getHandoffPlace().getAddress()).isNull();assertThat(b.getHandoffPlace().getLat()).isNotEqualTo(38.611234);
        assertThat(b.getHandoffPlace().getAvailability()).isEqualTo("area note");assertThat(unset.getHandoffPlace()).isNull();
    }
    @Test void bulkMoveRejectsOccupiedOrForeignBooksBeforeChangingAnyConnection() throws Exception {
        var a=copy(owner);var blocked=copy(owner);var foreign=copy(other);var target=batchTarget(owner);blocked.approveLoan();
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a,blocked),target,"STORAGE",false,""))).andExpect(status().isConflict());
        assertThat(a.getLocationId()).isEqualTo(home.getId());assertThat(target.getStorage()).isNull();
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a,foreign),target,"STORAGE",false,""))).andExpect(status().isForbidden());
        assertThat(a.getLocationId()).isEqualTo(home.getId());assertThat(target.getStorage()).isNull();
    }
    @Test void bulkMoveRequiresFreshBookAndTargetStateAndRejectsDuplicates() throws Exception {
        var a=copy(owner);var target=batchTarget(owner);
        String body=batchBody(java.util.List.of(a),target,"STORAGE",false,"");
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(body.replace(a.getUpdatedAt().toString(),a.getUpdatedAt().minusDays(1).toString()))).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(body.replace("new exact address","stale address"))).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a,a),target,"STORAGE",false,""))).andExpect(status().isBadRequest());
        assertThat(a.getLocationId()).isEqualTo(home.getId());assertThat(target.getStorage()).isNull();
    }
    @Test void bulkHandoffRequiresExactDisclosureConfirmationAndBroadLabelWithoutMovingStorage() throws Exception {
        var a=copy(owner);var b=copy(owner);var target=batchTarget(owner);
        a.changeHandoffPlace(HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"old station","old public",37.5,127.5,null));
        b.changeHandoffPlace(HandoffPlace.of(HandoffPlace.Visibility.AREA,"old region",null,37.5,127.5,null));
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a,b),target,"HANDOFF",false,"new region"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a,b),target,"HANDOFF",true,""))).andExpect(status().isBadRequest());
        assertThat(a.getHandoffSource()).isNull();assertThat(b.getHandoffPlace().getLabel()).isEqualTo("old region");
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a,b),target,"HANDOFF",true,"new region"))).andExpect(status().isOk());
        assertThat(a.getLocationId()).isEqualTo(home.getId());assertThat(b.getLocationId()).isEqualTo(home.getId());assertThat(target.getStorage()).isNull();
    }
    @Test void bulkMoveRejectsInactiveAndForeignTargets() throws Exception {
        var a=copy(owner);var target=batchTarget(owner);target.setActive(false);
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a),target,"STORAGE",false,""))).andExpect(status().isConflict());
        var otherTarget=batchTarget(other);
        mvc.perform(post("/api/v1/user-books/inventory/locations/batch").contentType("application/json").content(batchBody(java.util.List.of(a),otherTarget,"STORAGE",false,""))).andExpect(status().isForbidden());
        assertThat(a.getLocationId()).isEqualTo(home.getId());
    }

}
