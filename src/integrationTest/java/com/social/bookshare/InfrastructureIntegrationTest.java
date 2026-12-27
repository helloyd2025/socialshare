package com.social.bookshare;

import static org.assertj.core.api.Assertions.assertThat;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import com.social.bookshare.domain.*;
import com.social.bookshare.repository.BookRepository;
import com.social.bookshare.utils.GeometryUtils;
import jakarta.persistence.EntityManager;
import com.social.bookshare.service.GiveawayService;
import static com.social.bookshare.service.GiveawayService.Action.*;

@Testcontainers
@SpringBootTest
@org.springframework.context.annotation.Import(InfrastructureIntegrationTest.TestTimeConfig.class)
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
class InfrastructureIntegrationTest {
    static final java.time.Instant START=java.time.Instant.parse("2026-12-19T00:00:00Z");
    static class MutableClock extends java.time.Clock {
        private final java.util.concurrent.atomic.AtomicReference<java.time.Instant> now;
        private final java.time.ZoneId zone;
        MutableClock() { this(new java.util.concurrent.atomic.AtomicReference<>(START),java.time.ZoneOffset.UTC); }
        private MutableClock(java.util.concurrent.atomic.AtomicReference<java.time.Instant> now,java.time.ZoneId zone) { this.now=now; this.zone=zone; }
        void set(java.time.Instant time) { now.set(time); }
        public java.time.Instant instant() { return now.get(); }
        public java.time.ZoneId getZone() { return zone; }
        public java.time.Clock withZone(java.time.ZoneId zone) { return new MutableClock(now,zone); }
    }
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods=false)
    static class TestTimeConfig {
        @org.springframework.context.annotation.Bean @org.springframework.context.annotation.Primary
        MutableClock testClock() { return new MutableClock(); }
    }
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("postgis/postgis:17-3.7").asCompatibleSubstituteFor("postgres"));
    @Container
    static final GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", postgres::getJdbcUrl);
        p.add("spring.datasource.username", postgres::getUsername);
        p.add("spring.datasource.password", postgres::getPassword);
        p.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        p.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        p.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        p.add("spring.flyway.enabled", () -> "true");
        p.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        p.add("spring.jpa.properties.hibernate.hbm2ddl.halt_on_error", () -> "true");
        p.add("spring.sql.init.mode", () -> "never");
        p.add("loans.expiry.enabled", () -> "false");
        p.add("notifications.outbox.enabled", () -> "false");
        p.add("spring.data.redis.host", redis::getHost);
        p.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        p.add("jwt.secret", () -> "integration-only-jwt-secret-at-least-32-bytes-long");
        p.add("secret.encryption.key", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        p.add("data4library.api.key", () -> "integration-only");
        p.add("genai.api.key", () -> "integration-only");
    }

    @Autowired EntityManager entities;
    @Autowired BookRepository books;
    @Autowired GeometryUtils geometry;
    @Autowired RedissonClient redisson;
    @Autowired org.flywaydb.core.Flyway flyway;
    @Autowired com.social.bookshare.repository.LoanApplicationRepository applications;
    @Autowired com.social.bookshare.repository.LoanHistoryRepository histories;
    @Autowired com.social.bookshare.service.UserBookService userBookService;
    @Autowired com.social.bookshare.service.SavedPlaceService savedPlaceService;
    @Autowired com.social.bookshare.service.LoanHistoryService loans;
    @Autowired com.social.bookshare.service.LoanApplicationExpiryService expiry;
    @Autowired com.social.bookshare.service.LoanApplicationExpirySweep sweep;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired MutableClock testClock;
    @Autowired com.social.bookshare.repository.NotificationOutboxRepository outbox;
    @Autowired com.social.bookshare.service.NotificationOutboxDispatcher dispatcher;
    @Autowired com.social.bookshare.service.NotificationOutboxDelivery delivery;
    @Autowired com.social.bookshare.service.NotificationPayloadCodec payloadCodec;
    @Autowired com.social.bookshare.service.LoanQueryService queries;
    @Autowired com.social.bookshare.service.LoanExtensionService extensions;
    @Autowired com.social.bookshare.repository.LoanExtensionRepository extensionRows;
    @Autowired GiveawayService giveaways;
    @Autowired com.social.bookshare.service.LoanPickupExpiryService pickups;
    @Autowired com.social.bookshare.service.LoanPickupExpirySweep pickupSweep;
    @Autowired com.social.bookshare.service.TransactionLocationService transactionLocations;
    @Autowired com.social.bookshare.service.BookService bookService;
    @Autowired tools.jackson.databind.ObjectMapper httpJson;
    @Autowired com.social.bookshare.repository.GiveawayHistoryRepository giveawayRows;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.social.bookshare.service.NotificationService notifications;
    record Scenario(Long book,Long owner,Long first,Long second) {}
    private final java.util.List<Scenario> committedScenarios=new java.util.ArrayList<>();
    @org.junit.jupiter.api.BeforeEach void resetClock() { testClock.set(START); }
    @org.junit.jupiter.api.AfterEach void cleanCommittedScenarios() {
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> outbox.deleteAllInBatch());
        for (var scenario:committedScenarios) {
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                entities.createQuery("delete from GiveawayHistory g where g.userBook.id=:id").setParameter("id",scenario.book()).executeUpdate();
                entities.createQuery("delete from LoanApplication a where a.userBook.id=:id").setParameter("id",scenario.book()).executeUpdate();
                entities.createQuery("delete from LoanExtension e where e.loanHistory.userBook.id=:id").setParameter("id",scenario.book()).executeUpdate();
                entities.createQuery("delete from LoanHistory h where h.userBook.id=:id").setParameter("id",scenario.book()).executeUpdate();
                entities.createQuery("delete from UserBook b where b.id=:id").setParameter("id",scenario.book()).executeUpdate();
            });
        }
    }
    Scenario scenario() {
        var scenario=new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            var book=persistCopy();
            return new Scenario(book.getId(),book.getOwnerId(),persistBorrower(),persistBorrower());
        });
        committedScenarios.add(scenario); return scenario;
    }
    Long persistBorrower() {
        String key=UUID.randomUUID().toString();
        var user=User.builder().email(key+"@example.test").name(key).password("fixture")
                .role(User.Role.USER).encryptionSalt(new byte[16]).build();
        entities.persist(user); return user.getId();
    }
    void consentFixture(MeetingAgreement meeting) {
        meeting.propose("Public pickup","meeting-only",37.5,127.5,testClock.instant());
        meeting.confirm(meeting.getRevision(),testClock.instant());
    }
    void agreeGiftFixture(Long id) {
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> consentFixture(giveawayRows.findByIdForUpdate(id).orElseThrow().getMeeting()));
    }
    void act(Scenario s,Long actor,Long target,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction action) {
        if(action==com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_LOAN) {
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                histories.findApprovedForUpdate(s.book()).filter(h -> !h.isPickupExpired(testClock.instant())).ifPresent(h -> consentFixture(h.getMeeting()));
            });
        }
        loans.processAction(s.book(),actor,target,action,null);
    }
    Long pickupApproval(Scenario s) {
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        act(s,s.second(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        act(s,s.owner(),s.first(),com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.APPROVE_LOAN);
        return queries.contracts(s.first(),s.book(),0,20).items().getFirst().id();
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(longs={-1,0,1})
    void pickupConfirmationHasAnExclusiveUtcDeadlineAndExpiryCommitsWithConflict(long microseconds) {
        var s=scenario(); Long id=pickupApproval(s); var approved=queries.contract(s.first(),id);
        assertThat(approved.approvedAt()).isEqualTo(START); assertThat(approved.pickupExpiresAt()).isEqualTo(START.plus(Duration.ofHours(72)));
        testClock.set(approved.pickupExpiresAt().plusNanos(microseconds*1000));
        if(microseconds<0) {
            assertThat(transactionLocations.loan(s.first(),id).ownerId()).isEqualTo(s.owner());
            act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_LOAN);
            assertThat(queries.contract(s.first(),id).loanDate()).isEqualTo(testClock.instant());
            assertThat(pickupSweep.runBatch()).isZero();
        } else {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> transactionLocations.loan(s.first(),id)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
            assertThat(queries.contract(s.first(),id).status()).isEqualTo(LoanHistory.LoanStatus.EXPIRED);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_LOAN))
                    .isInstanceOf(com.social.bookshare.service.LoanPickupExpiredException.class);
            assertThat(histories.findById(id).orElseThrow().getLoanStatus()).isEqualTo(LoanHistory.LoanStatus.EXPIRED);
            assertThat(copyState(s.book()).status()).isEqualTo(UserBook.Status.AVAILABLE);
            assertThat(pickupSweep.runBatch()).isZero();
            var events=outbox.findAll().stream().map(e -> payloadCodec.decode(e.getPayload())).filter(e -> e.getType().equals("LOAN:PICKUP:EXPIRED")).toList();
            assertThat(events).extracting(com.social.bookshare.dto.NotificationMessage::getReceiverId).containsExactlyInAnyOrder(s.owner(),s.first());
            assertThat(queries.applications(s.second(),s.book(),0,20).items().getFirst().status()).isEqualTo(LoanApplication.Status.REJECTED);
        }
    }
    @Test void pickupExpiryWorkersAndConfirmationCannotProduceDuplicateExpiryOrLateLoan() throws Exception {
        var s=scenario(); Long id=pickupApproval(s); testClock.set(START.plus(Duration.ofHours(72)));
        var results=race(() -> act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_LOAN),() -> pickups.expireBook(s.book()));
        assertThat(results.getFirst()).isFalse();
        assertThat(histories.findById(id).orElseThrow().getLoanStatus()).isEqualTo(LoanHistory.LoanStatus.EXPIRED);
        assertThat(outbox.findAll().stream().map(e -> payloadCodec.decode(e.getPayload())).filter(e -> e.getType().equals("LOAN:PICKUP:EXPIRED"))).hasSize(2);
        var other=scenario(); Long second=pickupApproval(other); testClock.set(testClock.instant().plus(Duration.ofHours(72)));
        var wins=new java.util.concurrent.atomic.AtomicInteger();
        race(() -> { if(pickups.expireBook(other.book())) wins.incrementAndGet(); },() -> { if(pickups.expireBook(other.book())) wins.incrementAndGet(); });
        assertThat(wins.get()).isEqualTo(1); assertThat(histories.findById(second).orElseThrow().getLoanStatus()).isEqualTo(LoanHistory.LoanStatus.EXPIRED);
    }
    @Test void pickupExpiryAndOutboxRollbackTogetherAndWorkersCanRetry() {
        var s=scenario(); Long id=pickupApproval(s); testClock.set(START.plus(Duration.ofHours(72)));
        long before=outbox.count();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            pickups.expireBook(s.book()); throw new IllegalStateException("rollback expiry");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(histories.findById(id).orElseThrow().getLoanStatus()).isEqualTo(LoanHistory.LoanStatus.APPROVED);
        assertThat(copyState(s.book()).status()).isEqualTo(UserBook.Status.PENDING_LOAN); assertThat(outbox.count()).isEqualTo(before);
        assertThat(pickupSweep.runBatch()).isEqualTo(1); assertThat(pickupSweep.runBatch()).isZero();
    }
    @Test @Transactional void privateSearchReturnsDistanceBucketsAndOnlyExplicitPublicHandoff() throws Exception {
        var copy=persistCopy();
        var result=bookService.getIntegratedBookLocations(copy.getBook().getIsbn13(),37,127,0.5,1);
        assertThat(result).hasSize(1); assertThat(result.getFirst().userBookId()).isEqualTo(copy.getId());
        assertThat(result.getFirst().shareType()).isEqualTo(ShareType.RENT);
        assertThat(result.getFirst().distanceMinKm()).isZero(); assertThat(result.getFirst().distanceMaxKm()).isEqualTo(1);
        assertThat(result.getFirst().highlight()).isFalse();
        String json=httpJson.writeValueAsString(result);
        var item=httpJson.readTree(json).get(0);
        assertThat(item.has("address")).isFalse(); assertThat(item.has("lat")).isFalse(); assertThat(item.has("lon")).isFalse();
        assertThat(item.path("handoffPlace").path("address").asText()).isEqualTo("public-only");
        assertThat(item.path("handoffPlace").path("visibility").asText()).isEqualTo("PUBLIC");
        assertThat(json).doesNotContain("\"distance\"",copy.getLocation().getAddress());
    }
    @Test @Transactional void registrationRoundTripsHandoffThroughRealRedisAndPersistsReusablePlace() throws Exception {
        var copy=persistCopy();
        var request=httpJson.readValue("""
            {"title":"Saved place registration","author":"Fixture","publisher":"Fixture","class_nm":"LITERATURE","volume":1,
             "label":"home","shareType":"RENT","loanPeriodDays":14,"status":"AVAILABLE",
             "handoffPlace":{"visibility":"PUBLIC","label":"Station","address":"public-only","lat":37.5,"lon":127.5}}
            """,com.social.bookshare.dto.request.BookRegisterRequest.class);
        userBookService.requestBookRegistration(copy.getOwnerId(),request);
        userBookService.confirmBookRegistration(copy.getOwnerId(),true);
        assertThat(savedPlaceService.list(copy.getOwnerId())).hasSize(1);
        assertThat(savedPlaceService.list(copy.getOwnerId()).getFirst().place().getLat()).isEqualTo(37.5);
    }
    Scenario giveawayScenario() {
        var s=scenario();
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status ->
            entities.find(UserBook.class,s.book()).changeSharingPolicy(ShareType.GIVEAWAY,null));
        return s;
    }
    Long receiverLocation(Long user) {
        return new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            var location=Location.builder().user(entities.find(User.class,user)).label("receiver").address("fixture")
                    .location(geometry.createPoint(128,38)).isActive(true).build();
            entities.persist(location); return location.getId();
        });
    }
    GiveawayService.View giftRequest(Scenario s,Long receiver) {
        return giveaways.request(receiver,s.book(),receiverLocation(receiver),"Giveaway fixture");
    }
    record CopyState(Long owner,Long location,UserBook.Status status,Long metadata) {}
    CopyState copyState(Long id) {
        return new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            var book=entities.find(UserBook.class,id);
            return new CopyState(book.getOwnerId(),book.getLocationId(),book.getStatus(),book.getBook().getId());
        });
    }
    void updateLocation(Long id,boolean active) {
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status ->
            entities.find(Location.class,id).updateLocation(null,active));
    }
    @Test void giveawayCompletionTransfersSameCopyAndProducesOutboxForEveryParty() {
        var s=giveawayScenario(); var before=copyState(s.book());
        var first=giftRequest(s,s.first()); var other=giftRequest(s,s.second());
        assertThat(copyState(s.book()).status()).isEqualTo(UserBook.Status.AVAILABLE);
        giveaways.process(s.owner(),first.id(),APPROVE); agreeGiftFixture(first.id());
        assertThat(giveaways.get(s.second(),other.id()).status()).isEqualTo(GiveawayHistory.Status.CLOSED);
        assertThat(copyState(s.book()).owner()).isEqualTo(s.owner());
        giveaways.process(s.owner(),first.id(),DELIVERY);
        assertThat(copyState(s.book()).owner()).isEqualTo(s.owner());
        testClock.set(START.plusSeconds(1));
        giveaways.process(s.first(),first.id(),COMPLETION);
        var after=copyState(s.book());
        assertThat(after.owner()).isEqualTo(s.first()); assertThat(after.location()).isEqualTo(first.receiverLocationId());
        assertThat(after.metadata()).isEqualTo(before.metadata()); assertThat(after.status()).isEqualTo(UserBook.Status.HIDDEN);
        var history=giveaways.get(s.owner(),first.id());
        assertThat(history.giverId()).isEqualTo(s.owner()); assertThat(history.receiverId()).isEqualTo(s.first());
        assertThat(history.completedAt()).isEqualTo(START.plusSeconds(1));
        assertThat(giveaways.list(s.second(),s.book(),0,20).totalElements()).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> giveaways.get(s.second(),first.id())).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        var events=outbox.findAll().stream().map(e -> payloadCodec.decode(e.getPayload())).toList();
        assertThat(events).hasSize(6);
        for(var event:events) {
            Long receiver=switch(event.getType()) {
                case "GIVEAWAY:REQUEST", "GIVEAWAY:COMPLETION" -> s.owner();
                case "GIVEAWAY:CLOSED" -> s.second();
                default -> s.first();
            };
            assertThat(event.getReceiverId()).isEqualTo(receiver);
            assertThat(event.getContent()).containsEntry("userBookId",s.book().toString());
            assertThat(event.getEventId()).isNotBlank();
        }
        assertThat(dispatcher.dispatchBatch()).isEqualTo(6);
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void approvedGiveawayCancellationByEitherPartyHidesBookAndNeverReopensClosedRequests(boolean giver) {
        var s=giveawayScenario(); var before=copyState(s.book());
        var first=giftRequest(s,s.first()); var other=giftRequest(s,s.second());
        giveaways.process(s.owner(),first.id(),APPROVE); agreeGiftFixture(first.id());
        testClock.set(START.plus(Duration.ofDays(365))); // No implicit approval expiry.
        Long actor=giver?s.owner():s.first();
        giveaways.process(actor,first.id(),CANCEL);
        var after=copyState(s.book()); assertThat(after.owner()).isEqualTo(before.owner());
        assertThat(after.location()).isEqualTo(before.location()); assertThat(after.status()).isEqualTo(UserBook.Status.HIDDEN);
        assertThat(giveaways.get(s.first(),first.id()).processedById()).isEqualTo(actor);
        var cancelEvent=outbox.findAll().stream().map(e -> payloadCodec.decode(e.getPayload()))
                .filter(e -> e.getType().equals("GIVEAWAY:CANCEL")).findFirst().orElseThrow();
        assertThat(cancelEvent.getReceiverId()).isEqualTo(giver?s.first():s.owner());
        assertThat(giveaways.get(s.second(),other.id()).status()).isEqualTo(GiveawayHistory.Status.CLOSED);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> giftRequest(s,s.second())).isInstanceOf(com.social.bookshare.service.LoanConflictException.class);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var book=entities.find(UserBook.class,s.book()); book.updateUserBook(book.getLocation(),null,UserBook.Status.AVAILABLE);
        });
        assertThat(giftRequest(s,s.second()).status()).isEqualTo(GiveawayHistory.Status.REQUESTED);
    }
    @Test void simultaneousGiveawayRequestsAndApprovalsHaveOnlyOneWinner() throws Exception {
        var s=giveawayScenario(); Long location=receiverLocation(s.first());
        assertThat(race(() -> giveaways.request(s.first(),s.book(),location,null),() -> giveaways.request(s.first(),s.book(),location,null)))
                .containsExactlyInAnyOrder(true,false);
        Long first=giveaways.list(s.first(),s.book(),0,20).items().getFirst().id();
        Long other=giftRequest(s,s.second()).id();
        assertThat(race(() -> giveaways.process(s.owner(),first,APPROVE),() -> giveaways.process(s.owner(),other,APPROVE)))
                .containsExactlyInAnyOrder(true,false);
        assertThat(giveaways.giverRequests(s.owner(),s.book(),0,20).items()).extracting(GiveawayService.View::status)
                .containsExactlyInAnyOrder(GiveawayHistory.Status.APPROVED,GiveawayHistory.Status.CLOSED);
    }
    @Test void deliveryAndCancellationRaceKeepsOneValidOutcome() throws Exception {
        var s=giveawayScenario(); Long id=giftRequest(s,s.first()).id(); giveaways.process(s.owner(),id,APPROVE); agreeGiftFixture(id);
        var results=race(() -> giveaways.process(s.owner(),id,DELIVERY),() -> giveaways.process(s.first(),id,CANCEL));
        assertThat(results).containsExactlyInAnyOrder(true,false);
        assertThat(giveaways.get(s.owner(),id).status()).isEqualTo(results.getFirst()?GiveawayHistory.Status.DELIVERED:GiveawayHistory.Status.CANCELED);
        assertThat(copyState(s.book()).status()).isEqualTo(results.getFirst()?UserBook.Status.PENDING_GIVEAWAY:UserBook.Status.HIDDEN);
        assertThat(copyState(s.book()).owner()).isEqualTo(s.owner());
    }
    @Test void parallelCompletionTransfersOwnershipAndNotifiesOnlyOnce() throws Exception {
        var s=giveawayScenario(); Long id=giftRequest(s,s.first()).id();
        giveaways.process(s.owner(),id,APPROVE); agreeGiftFixture(id); giveaways.process(s.owner(),id,DELIVERY);
        assertThat(race(() -> giveaways.process(s.first(),id,COMPLETION),() -> giveaways.process(s.first(),id,COMPLETION)))
                .containsExactlyInAnyOrder(true,false);
        assertThat(copyState(s.book()).owner()).isEqualTo(s.first());
        assertThat(outbox.findAll().stream().map(e -> payloadCodec.decode(e.getPayload())).filter(e -> e.getType().equals("GIVEAWAY:COMPLETION"))).hasSize(1);
        assertThat(giveaways.get(s.owner(),id).status()).isEqualTo(GiveawayHistory.Status.COMPLETED);
    }
    @Test void giveawayChecksLocationAgainAtApprovalAndCompletionAndCanResumeAfterReactivation() {
        var s=giveawayScenario(); var request=giftRequest(s,s.first()); var before=copyState(s.book());
        updateLocation(request.receiverLocationId(),false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> giveaways.process(s.owner(),request.id(),APPROVE)).isInstanceOf(com.social.bookshare.service.LoanConflictException.class);
        assertThat(giveaways.get(s.first(),request.id()).status()).isEqualTo(GiveawayHistory.Status.REQUESTED);
        updateLocation(request.receiverLocationId(),true); giveaways.process(s.owner(),request.id(),APPROVE); agreeGiftFixture(request.id()); giveaways.process(s.owner(),request.id(),DELIVERY);
        updateLocation(request.receiverLocationId(),false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> giveaways.process(s.first(),request.id(),COMPLETION)).isInstanceOf(com.social.bookshare.service.LoanConflictException.class);
        assertThat(copyState(s.book()).owner()).isEqualTo(before.owner()); assertThat(copyState(s.book()).location()).isEqualTo(before.location());
        assertThat(giveaways.get(s.first(),request.id()).status()).isEqualTo(GiveawayHistory.Status.DELIVERED);
        updateLocation(request.receiverLocationId(),true); giveaways.process(s.first(),request.id(),COMPLETION);
        assertThat(copyState(s.book()).owner()).isEqualTo(s.first());
    }
    @Test void locationDeactivationAndCompletionHaveAConsistentSerialOutcome() throws Exception {
        var s=giveawayScenario(); var request=giftRequest(s,s.first());
        giveaways.process(s.owner(),request.id(),APPROVE); agreeGiftFixture(request.id()); giveaways.process(s.owner(),request.id(),DELIVERY);
        var result=race(() -> giveaways.process(s.first(),request.id(),COMPLETION),() -> updateLocation(request.receiverLocationId(),false));
        assertThat(result.get(1)).isTrue();
        assertThat(copyState(s.book()).owner()).isEqualTo(result.getFirst()?s.first():s.owner());
        assertThat(giveaways.get(s.owner(),request.id()).status()).isEqualTo(result.getFirst()?GiveawayHistory.Status.COMPLETED:GiveawayHistory.Status.DELIVERED);
    }
    @Test void ownershipTransferKeepsOldLoanAndGiveawayPartiesAcrossAnotherGiveaway() {
        var s=scenario(); Long loan=activeContract(s);
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_RETURN);
        act(s,s.owner(),s.first(),com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_RETURN);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> entities.find(UserBook.class,s.book()).changeSharingPolicy(ShareType.GIVEAWAY,null));
        var first=giftRequest(s,s.second()); giveaways.process(s.owner(),first.id(),APPROVE); agreeGiftFixture(first.id()); giveaways.process(s.owner(),first.id(),DELIVERY); giveaways.process(s.second(),first.id(),COMPLETION);
        assertThat(queries.contract(s.owner(),loan).ownerId()).isEqualTo(s.owner());
        assertThat(queries.contract(s.first(),loan).borrowerId()).isEqualTo(s.first());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> queries.contract(s.second(),loan)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(giveaways.giverRequests(s.second(),s.book(),0,20).totalElements()).isZero();
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var book=entities.find(UserBook.class,s.book()); book.updateUserBook(book.getLocation(),null,UserBook.Status.AVAILABLE);
        });
        var second=giftRequest(s,s.first()); giveaways.process(s.second(),second.id(),APPROVE); agreeGiftFixture(second.id()); giveaways.process(s.second(),second.id(),DELIVERY); giveaways.process(s.first(),second.id(),COMPLETION);
        assertThat(giveaways.get(s.owner(),first.id()).giverId()).isEqualTo(s.owner());
        assertThat(giveaways.get(s.second(),first.id()).receiverId()).isEqualTo(s.second());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> giveaways.get(s.first(),first.id())).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(copyState(s.book()).owner()).isEqualTo(s.first());
    }
    @Test void newOwnerCannotApproveLoanApplicationsSubmittedToPreviousOwner() {
        var s=scenario(); act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        act(s,s.second(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> entities.find(UserBook.class,s.book()).changeSharingPolicy(ShareType.GIVEAWAY,null));
        var gift=giftRequest(s,s.second()); giveaways.process(s.owner(),gift.id(),APPROVE); agreeGiftFixture(gift.id()); giveaways.process(s.owner(),gift.id(),DELIVERY); giveaways.process(s.second(),gift.id(),COMPLETION);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var book=entities.find(UserBook.class,s.book()); book.changeSharingPolicy(ShareType.RENT,14); book.updateUserBook(book.getLocation(),null,UserBook.Status.AVAILABLE);
        });
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> act(s,s.second(),s.first(),com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.APPROVE_LOAN))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(queries.applications(s.first(),s.book(),0,20).items().getFirst().ownerId()).isEqualTo(s.owner());
        assertThat(histories.findLoanHistoryApproved(s.book(),s.first())).isEmpty();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> act(s,s.second(),s.first(),com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REJECT_LOAN))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CANCEL_LOAN);
        var canceled=queries.contracts(s.owner(),s.book(),0,20).items().getFirst();
        assertThat(canceled.ownerId()).isEqualTo(s.owner()); assertThat(canceled.status()).isEqualTo(LoanHistory.LoanStatus.CANCELED);
        assertThat(queries.contracts(s.second(),s.book(),0,20).totalElements()).isZero();
        // Becoming owner does not remove the applicant's right to cancel an older request.
        act(s,s.second(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CANCEL_LOAN);
        assertThat(queries.contracts(s.owner(),s.book(),0,20).totalElements()).isEqualTo(2);
        assertThat(queries.contracts(s.second(),s.book(),0,20).items().getFirst().ownerId()).isEqualTo(s.owner());
        var event=outbox.findAll().stream().map(e -> payloadCodec.decode(e.getPayload()))
                .filter(e -> e.getType().equals("LOAN:CANCEL")).findFirst().orElseThrow();
        assertThat(event.getReceiverId()).isEqualTo(s.owner());
    }
    @Test void giveawayRollbackAndNotificationFailureCannotPartiallyTransferOwnership() {
        var s=giveawayScenario(); var before=copyState(s.book()); var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        Long location=receiverLocation(s.first());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            giveaways.request(s.first(),s.book(),location,null); throw new IllegalStateException("rollback request");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(giveaways.list(s.first(),s.book(),0,20).totalElements()).isZero(); assertThat(outbox.findAll()).isEmpty();
        var request=giveaways.request(s.first(),s.book(),location,null); var other=giftRequest(s,s.second());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            giveaways.process(s.owner(),request.id(),APPROVE); agreeGiftFixture(request.id()); throw new IllegalStateException("rollback approval");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(giveaways.get(s.second(),other.id()).status()).isEqualTo(GiveawayHistory.Status.REQUESTED);
        assertThat(copyState(s.book()).status()).isEqualTo(UserBook.Status.AVAILABLE); assertThat(outbox.findAll()).hasSize(2);
        giveaways.process(s.owner(),request.id(),APPROVE); agreeGiftFixture(request.id()); giveaways.process(s.owner(),request.id(),DELIVERY);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            giveaways.process(s.first(),request.id(),COMPLETION); throw new IllegalStateException("rollback completion");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(copyState(s.book()).owner()).isEqualTo(before.owner()); assertThat(copyState(s.book()).location()).isEqualTo(before.location());
        assertThat(giveaways.get(s.first(),request.id()).status()).isEqualTo(GiveawayHistory.Status.DELIVERED); assertThat(outbox.findAll()).hasSize(5);
        giveaways.process(s.first(),request.id(),COMPLETION);
        var event=outbox.findAll().stream().filter(e -> payloadCodec.decode(e.getPayload()).getType().equals("GIVEAWAY:COMPLETION")).findFirst().orElseThrow();
        org.mockito.Mockito.doThrow(new IllegalStateException("Redis unavailable")).when(notifications).sendNotification(org.mockito.ArgumentMatchers.any());
        assertThat(delivery.deliver(event.getId())).isFalse(); assertThat(copyState(s.book()).owner()).isEqualTo(s.first());
        testClock.set(outbox.findById(event.getId()).orElseThrow().getNextAttemptAt());
        org.mockito.Mockito.doCallRealMethod().when(notifications).sendNotification(org.mockito.ArgumentMatchers.any());
        assertThat(delivery.deliver(event.getId())).isTrue(); assertThat(outbox.findById(event.getId()).orElseThrow().getAttempts()).isEqualTo(2);
    }
    Long activeContract(Scenario s) {
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        act(s,s.owner(),s.first(),com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.APPROVE_LOAN);
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_LOAN);
        return queries.contracts(s.first(),s.book(),0,20).items().getFirst().id();
    }
    java.util.List<Boolean> race(Runnable first,Runnable second) throws Exception {
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var ready=new java.util.concurrent.CountDownLatch(2); var go=new java.util.concurrent.CountDownLatch(1);
            java.util.function.Function<Runnable,java.util.concurrent.Callable<Boolean>> task=action -> () -> {
                ready.countDown(); go.await();
                try { action.run(); return true; }
                catch(com.social.bookshare.service.LoanConflictException conflict) { return false; }
            };
            var a=executor.submit(task.apply(first)); var b=executor.submit(task.apply(second));
            assertThat(ready.await(10,TimeUnit.SECONDS)).isTrue(); go.countDown();
            return java.util.List.of(a.get(30,TimeUnit.SECONDS),b.get(30,TimeUnit.SECONDS));
        }
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(longs={-1,0,1})
    void extensionDeadlineUsesExactUtcBoundary(long microseconds) {
        var s=scenario(); Long id=activeContract(s); var before=queries.contract(s.first(),id);
        testClock.set(before.dueDate().plusNanos(microseconds*1000));
        if(microseconds<0) {
            var request=extensions.request(s.first(),id,14,"UTC boundary");
            assertThat(request.requestedAt()).isEqualTo(testClock.instant());
            testClock.set(before.dueDate().plus(Duration.ofDays(2)));
            extensions.process(s.owner(),id,request.id(),com.social.bookshare.service.LoanExtensionService.Action.APPROVE);
            var after=queries.contract(s.first(),id);
            assertThat(after.dueDate()).isEqualTo(before.dueDate().plus(Duration.ofDays(14)));
            assertThat(after.extensionCount()).isEqualTo(1); assertThat(after.loanDays()).isEqualTo(before.loanDays());
            assertThat(extensions.list(s.owner(),id,0,20).items().getFirst().status()).isEqualTo(LoanExtension.Status.APPROVED);
        } else {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> extensions.request(s.first(),id,7,null))
                    .isInstanceOf(com.social.bookshare.service.LoanExtensionService.Conflict.class)
                    .extracting("code").isEqualTo("LOAN_EXTENSION_DEADLINE_PASSED");
            assertThat(extensions.list(s.first(),id,0,20).totalElements()).isZero();
        }
    }
    @Test void extensionRejectionAndCancellationAllowReapplicationAndNotifyCorrectParties() {
        var s=scenario(); Long id=activeContract(s); var before=queries.contract(s.first(),id);
        var first=extensions.request(s.first(),id,1,"First");
        extensions.process(s.owner(),id,first.id(),com.social.bookshare.service.LoanExtensionService.Action.REJECT);
        var second=extensions.request(s.first(),id,14,"Second");
        extensions.process(s.first(),id,second.id(),com.social.bookshare.service.LoanExtensionService.Action.CANCEL);
        var third=extensions.request(s.first(),id,7,"Third");
        extensions.process(s.owner(),id,third.id(),com.social.bookshare.service.LoanExtensionService.Action.APPROVE);
        assertThat(extensions.list(s.first(),id,0,20).items()).extracting(com.social.bookshare.service.LoanExtensionService.View::status)
                .containsExactly(LoanExtension.Status.APPROVED,LoanExtension.Status.CANCELED,LoanExtension.Status.REJECTED);
        assertThat(queries.contract(s.first(),id).dueDate()).isEqualTo(before.dueDate().plus(Duration.ofDays(7)));
        assertThat(queries.contract(s.first(),id).loanDays()).isEqualTo(14);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> extensions.request(s.first(),id,1,null))
                .isInstanceOf(com.social.bookshare.service.LoanConflictException.class);
        var events=outbox.findAll().stream().map(e -> payloadCodec.decode(e.getPayload())).filter(e -> e.getType().startsWith("EXTENSION:")).toList();
        assertThat(events).hasSize(6);
        for(var event:events) {
            assertThat(event.getReceiverId()).isEqualTo(event.getType().equals("EXTENSION:APPROVE") || event.getType().equals("EXTENSION:REJECT")?s.first():s.owner());
            assertThat(event.getContent()).containsEntry("loanHistoryId",id.toString());
            assertThat(event.getEventId()).isNotBlank();
        }
        assertThat(events.stream().filter(e -> e.getType().equals("EXTENSION:APPROVE")).findFirst().orElseThrow().getContent())
                .containsEntry("dueDate",before.dueDate().plus(Duration.ofDays(7)).toString());
        assertThat(dispatcher.dispatchBatch()).isEqualTo(9);
    }
    @Test void simultaneousExtensionRequestsAndApprovalsHaveOneWinnerEach() throws Exception {
        var s=scenario(); Long id=activeContract(s);
        assertThat(race(() -> extensions.request(s.first(),id,1,null),() -> extensions.request(s.first(),id,14,null)))
                .containsExactlyInAnyOrder(true,false);
        Long extension=extensions.list(s.first(),id,0,20).items().getFirst().id();
        var before=queries.contract(s.first(),id);
        assertThat(race(() -> extensions.process(s.owner(),id,extension,com.social.bookshare.service.LoanExtensionService.Action.APPROVE),
                () -> extensions.process(s.owner(),id,extension,com.social.bookshare.service.LoanExtensionService.Action.APPROVE)))
                .containsExactlyInAnyOrder(true,false);
        var view=extensions.list(s.first(),id,0,20).items().getFirst();
        assertThat(queries.contract(s.first(),id).dueDate()).isEqualTo(before.dueDate().plus(Duration.ofDays(view.requestedDays())));
        assertThat(queries.contract(s.first(),id).extensionCount()).isEqualTo(1);
        assertThat(outbox.findAll().stream().map(e -> payloadCodec.decode(e.getPayload())).filter(e -> e.getType().equals("EXTENSION:APPROVE"))).hasSize(1);
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value=com.social.bookshare.service.LoanExtensionService.Action.class,names={"REJECT","CANCEL"})
    void extensionApprovalRacingTerminalActionKeepsOneConsistentOutcome(com.social.bookshare.service.LoanExtensionService.Action other) throws Exception {
        var s=scenario(); Long id=activeContract(s); var before=queries.contract(s.first(),id);
        Long extension=extensions.request(s.first(),id,7,null).id();
        assertThat(race(() -> extensions.process(s.owner(),id,extension,com.social.bookshare.service.LoanExtensionService.Action.APPROVE),
                () -> extensions.process(other==com.social.bookshare.service.LoanExtensionService.Action.CANCEL?s.first():s.owner(),id,extension,other)))
                .containsExactlyInAnyOrder(true,false);
        boolean approved=extensions.list(s.first(),id,0,20).items().getFirst().status()==LoanExtension.Status.APPROVED;
        assertThat(queries.contract(s.first(),id).extensionCount()).isEqualTo(approved?1:0);
        assertThat(queries.contract(s.first(),id).dueDate()).isEqualTo(before.dueDate().plus(Duration.ofDays(approved?7:0)));
        assertThat(outbox.findAll()).hasSize(5);
    }
    @Test void extensionApprovalAndReturnRequestSerializeOnTheSameBook() throws Exception {
        var s=scenario(); Long id=activeContract(s); var before=queries.contract(s.first(),id);
        Long extension=extensions.request(s.first(),id,7,null).id();
        var results=race(() -> extensions.process(s.owner(),id,extension,com.social.bookshare.service.LoanExtensionService.Action.APPROVE),
                () -> act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_RETURN));
        assertThat(results.get(1)).isTrue();
        assertThat(queries.contract(s.first(),id).extensionCount()).isEqualTo(results.get(0)?1:0);
        assertThat(queries.contract(s.first(),id).dueDate()).isEqualTo(before.dueDate().plus(Duration.ofDays(results.get(0)?7:0)));
        UserBook.Status bookStatus=new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .execute(status -> entities.find(UserBook.class,s.book()).getStatus());
        assertThat(bookStatus).isEqualTo(UserBook.Status.PENDING_RETURN);
        act(s,s.owner(),s.first(),com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_RETURN);
        assertThat(queries.contract(s.first(),id).status()).isEqualTo(LoanHistory.LoanStatus.RETURNED);
    }
    @Test void pendingAndCompletedReturnPreventApprovalWithoutConsumingRequest() throws Exception {
        var s=scenario(); Long id=activeContract(s); var before=queries.contract(s.first(),id);
        Long extension=extensions.request(s.first(),id,7,null).id();
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_RETURN);
        assertThat(race(() -> extensions.process(s.owner(),id,extension,com.social.bookshare.service.LoanExtensionService.Action.APPROVE),
                () -> act(s,s.owner(),s.first(),com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_RETURN)))
                .containsExactly(false,true);
        assertThat(queries.contract(s.first(),id).dueDate()).isEqualTo(before.dueDate());
        assertThat(queries.contract(s.first(),id).extensionCount()).isZero();
        assertThat(extensions.list(s.first(),id,0,20).items().getFirst().status()).isEqualTo(LoanExtension.Status.REQUESTED);
        extensions.process(s.first(),id,extension,com.social.bookshare.service.LoanExtensionService.Action.CANCEL);
    }
    @Test void extensionRollbackAndNotificationRetryPreserveContractAtomicity() {
        var s=scenario(); Long id=activeContract(s); var before=queries.contract(s.first(),id);
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            extensions.request(s.first(),id,7,null); throw new IllegalStateException("rollback request");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(extensions.list(s.first(),id,0,20).totalElements()).isZero();
        assertThat(outbox.findAll()).hasSize(3);
        Long extension=extensions.request(s.first(),id,7,null).id();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            extensions.process(s.owner(),id,extension,com.social.bookshare.service.LoanExtensionService.Action.APPROVE);
            throw new IllegalStateException("rollback approval");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(queries.contract(s.first(),id).dueDate()).isEqualTo(before.dueDate());
        assertThat(queries.contract(s.first(),id).extensionCount()).isZero();
        assertThat(extensions.list(s.first(),id,0,20).items().getFirst().status()).isEqualTo(LoanExtension.Status.REQUESTED);
        assertThat(outbox.findAll()).hasSize(4);
        extensions.process(s.owner(),id,extension,com.social.bookshare.service.LoanExtensionService.Action.APPROVE);
        var event=outbox.findAll().stream().filter(e -> payloadCodec.decode(e.getPayload()).getType().equals("EXTENSION:APPROVE")).findFirst().orElseThrow();
        org.mockito.Mockito.doThrow(new IllegalStateException("Redis unavailable")).when(notifications).sendNotification(org.mockito.ArgumentMatchers.any());
        assertThat(delivery.deliver(event.getId())).isFalse();
        assertThat(queries.contract(s.first(),id).extensionCount()).isEqualTo(1);
        var retry=outbox.findById(event.getId()).orElseThrow(); testClock.set(retry.getNextAttemptAt());
        org.mockito.Mockito.doCallRealMethod().when(notifications).sendNotification(org.mockito.ArgumentMatchers.any());
        assertThat(delivery.deliver(event.getId())).isTrue();
        assertThat(outbox.findById(event.getId()).orElseThrow().getAttempts()).isEqualTo(2);
    }
    @Test void extensionDatabaseConstraintsRejectDuplicatePendingApprovedAndInvalidDays() throws Exception {
        var s=scenario(); Long id=activeContract(s);
        extensions.request(s.first(),id,7,null);
        try(var c=DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            c.setAutoCommit(false);
            String insert="INSERT INTO loan_extensions(loan_history_id,requested_days,status,requested_at,processed_at,version) VALUES("+id+",";
            var pending=c.setSavepoint();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> q.execute(insert+"1,'REQUESTED',now(),NULL,0)"))
                    .isInstanceOf(java.sql.SQLException.class).extracting("SQLState").isEqualTo("23505");
            c.rollback(pending);
            q.execute(insert+"14,'APPROVED',now(),now(),0)");
            var approved=c.setSavepoint();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> q.execute(insert+"1,'APPROVED',now(),now(),0)"))
                    .isInstanceOf(java.sql.SQLException.class).extracting("SQLState").isEqualTo("23505");
            c.rollback(approved);
            for(int days:new int[]{0,15}) {
                var invalid=c.setSavepoint();
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> q.execute(insert+days+",'REJECTED',now(),now(),0)"))
                        .isInstanceOf(java.sql.SQLException.class).extracting("SQLState").isEqualTo("23514");
                c.rollback(invalid);
            }
            c.rollback();
        }
    }
    @Test void v5MigrationPreservesExistingUtcContractAndOutbox() throws Exception {
        String database="extension_upgrade_"+UUID.randomUUID().toString().replace("-","");
        try(var c=DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            q.execute("CREATE DATABASE "+database);
        }
        String url="jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/"+database;
        org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("4").load().migrate();
        try(var c=DriverManager.getConnection(url,postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            q.execute("INSERT INTO users(id,email,name,password,role,is_tfa_enabled,encryption_salt) VALUES(1,'owner@example.test','owner','fixture','USER',false,'AA=='),(2,'borrower@example.test','borrower','fixture','USER',false,'AA==')");
            q.execute("INSERT INTO books(id,isbn13,title,volume,class_nm,author,publisher) VALUES(1,'9781234567897','fixture',1,'LITERATURE','author','publisher')");
            q.execute("INSERT INTO user_locations(id,user_id,address,location,is_active) VALUES(1,1,'fixture',ST_SetSRID(ST_MakePoint(127,37),4326),true)");
            q.execute("INSERT INTO user_books(id,owner_id,location_id,book_id,status,share_type,loan_period_days) VALUES(1,1,1,1,'LOANED','RENT',30)");
            q.execute("INSERT INTO loan_histories(id,user_book_id,owner_id,loaner_id,loan_status,loan_days,loan_date,due_date,extension_count) VALUES(1,1,1,2,'LOANED',30,'2026-12-19 00:00:00+00','2027-01-18 00:00:00+00',0)");
            q.execute("INSERT INTO notification_outbox(id,payload,status,attempts,created_at,next_attempt_at) VALUES('preserve-event','{}','PENDING',0,now(),now())");
            var migration=org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("5").load();
            assertThat(migration.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(migration.migrate().migrationsExecuted).isZero();
            try(var rows=q.executeQuery("SELECT loan_days,loan_date,due_date,extension_count FROM loan_histories WHERE id=1")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt("loan_days")).isEqualTo(30);
                assertThat(rows.getTimestamp("loan_date").toInstant()).isEqualTo(START);
                assertThat(rows.getTimestamp("due_date").toInstant()).isEqualTo(START.plus(Duration.ofDays(30)));
                assertThat(rows.getInt("extension_count")).isZero();
            }
            try(var rows=q.executeQuery("SELECT count(*) FROM notification_outbox WHERE id='preserve-event'")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isEqualTo(1);
            }
            try(var rows=q.executeQuery("SELECT count(*) FROM loan_extensions")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isZero();
            }
        }
    }
    @Test void v6MigrationPreservesExistingContractsExtensionsAndOutbox() throws Exception {
        String database="giveaway_upgrade_"+UUID.randomUUID().toString().replace("-","");
        try(var c=DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            q.execute("CREATE DATABASE "+database);
        }
        String url="jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/"+database;
        org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("5").load().migrate();
        try(var c=DriverManager.getConnection(url,postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            q.execute("INSERT INTO users(id,email,name,password,role,is_tfa_enabled,encryption_salt) VALUES(1,'owner@example.test','owner','fixture','USER',false,'AA=='),(2,'borrower@example.test','borrower','fixture','USER',false,'AA==')");
            q.execute("INSERT INTO books(id,isbn13,title,volume,class_nm,author,publisher) VALUES(1,'9781234567897','fixture',1,'LITERATURE','author','publisher')");
            q.execute("INSERT INTO user_locations(id,user_id,address,location,is_active) VALUES(1,1,'fixture',ST_SetSRID(ST_MakePoint(127,37),4326),true)");
            q.execute("INSERT INTO user_books(id,owner_id,location_id,book_id,status,share_type,loan_period_days) VALUES(1,1,1,1,'LOANED','RENT',30)");
            q.execute("INSERT INTO loan_histories(id,user_book_id,owner_id,loaner_id,loan_status,loan_days,loan_date,due_date,extension_count) VALUES(1,1,1,2,'LOANED',30,'2026-12-19 00:00:00+00','2027-01-18 00:00:00+00',0)");
            q.execute("INSERT INTO notification_outbox(id,payload,status,attempts,created_at,next_attempt_at) VALUES('preserve-event','{}','PENDING',0,now(),now())");
            q.execute("INSERT INTO loan_extensions(loan_history_id,requested_days,status,requested_at,version) VALUES(1,7,'REQUESTED','2026-12-19 00:00:00+00',0)");
            var migration=org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("6").load();
            assertThat(migration.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(migration.migrate().migrationsExecuted).isZero();
            try(var rows=q.executeQuery("SELECT loan_days,loan_date,due_date,extension_count FROM loan_histories WHERE id=1")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt("loan_days")).isEqualTo(30);
                assertThat(rows.getTimestamp("loan_date").toInstant()).isEqualTo(START);
                assertThat(rows.getTimestamp("due_date").toInstant()).isEqualTo(START.plus(Duration.ofDays(30)));
                assertThat(rows.getInt("extension_count")).isZero();
            }
            try(var rows=q.executeQuery("SELECT count(*) FROM notification_outbox WHERE id='preserve-event'")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isEqualTo(1);
            }
            try(var rows=q.executeQuery("SELECT count(*) FROM loan_extensions")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isEqualTo(1);
            }
            try(var rows=q.executeQuery("SELECT count(*) FROM giveaway_histories")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isZero();
            }
        }
    }
    @Test void v7MigrationPreservesDataAndGrantsLegacyApprovalGraceWithoutInventingApprovalTime() throws Exception {
        String database="pickup_upgrade_"+UUID.randomUUID().toString().replace("-","");
        try(var c=DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            q.execute("CREATE DATABASE "+database);
        }
        String url="jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/"+database;
        org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("6").load().migrate();
        try(var c=DriverManager.getConnection(url,postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            q.execute("INSERT INTO users(id,email,name,password,role,is_tfa_enabled,encryption_salt) VALUES(1,'owner@example.test','owner','fixture','USER',false,'AA=='),(2,'borrower@example.test','borrower','fixture','USER',false,'AA==')");
            q.execute("INSERT INTO books(id,isbn13,title,volume,class_nm,author,publisher) VALUES(1,'9781234567897','fixture',1,'LITERATURE','author','publisher')");
            q.execute("INSERT INTO user_locations(id,user_id,address,location,is_active) VALUES(1,1,'fixture',ST_SetSRID(ST_MakePoint(127,37),4326),true)");
            q.execute("INSERT INTO user_books(id,owner_id,location_id,book_id,status,share_type,loan_period_days) VALUES(1,1,1,1,'LOANED','RENT',30)");
            q.execute("INSERT INTO loan_histories(id,user_book_id,owner_id,loaner_id,loan_status,loan_days,loan_date,due_date,extension_count) VALUES(1,1,1,2,'LOANED',30,'2026-12-19 00:00:00+00','2027-01-18 00:00:00+00',0)");
            q.execute("INSERT INTO notification_outbox(id,payload,status,attempts,created_at,next_attempt_at) VALUES('preserve-event','{}','PENDING',0,now(),now())");
            q.execute("INSERT INTO loan_extensions(loan_history_id,requested_days,status,requested_at,version) VALUES(1,7,'REQUESTED','2026-12-19 00:00:00+00',0)");
            q.execute("INSERT INTO user_books(id,owner_id,location_id,book_id,status,share_type,loan_period_days) VALUES(2,1,1,1,'PENDING_LOAN','RENT',14)");
            q.execute("INSERT INTO loan_histories(id,user_book_id,owner_id,loaner_id,loan_status,created_at) VALUES(2,2,1,2,'APPROVED','2000-01-01 00:00:00')");
            java.time.Instant begin;
            try(var row=q.executeQuery("SELECT CURRENT_TIMESTAMP")) { row.next(); begin=row.getTimestamp(1).toInstant(); }
            var migration=org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("7").load();
            assertThat(migration.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(migration.migrate().migrationsExecuted).isZero();
            try(var rows=q.executeQuery("SELECT loan_days,loan_date,due_date,extension_count FROM loan_histories WHERE id=1")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt("loan_days")).isEqualTo(30);
                assertThat(rows.getTimestamp("loan_date").toInstant()).isEqualTo(START);
                assertThat(rows.getTimestamp("due_date").toInstant()).isEqualTo(START.plus(Duration.ofDays(30)));
                assertThat(rows.getInt("extension_count")).isZero();
            }
            try(var rows=q.executeQuery("SELECT count(*) FROM notification_outbox WHERE id='preserve-event'")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isEqualTo(1);
            }
            try(var rows=q.executeQuery("SELECT count(*) FROM loan_extensions")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isEqualTo(1);
            }
            try(var rows=q.executeQuery("SELECT count(*) FROM giveaway_histories")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isZero();
            }
            try(var row=q.executeQuery("SELECT approved_at,pickup_expires_at,CURRENT_TIMESTAMP as checked_at,created_at FROM loan_histories WHERE id=2")) {
                assertThat(row.next()).isTrue(); assertThat(row.getTimestamp("approved_at")).isNull();
                assertThat(row.getTimestamp("pickup_expires_at").toInstant()).isBetween(begin.plus(Duration.ofHours(72)),row.getTimestamp("checked_at").toInstant().plus(Duration.ofHours(72)));
                assertThat(row.getTimestamp("created_at").toLocalDateTime()).isEqualTo(java.time.LocalDateTime.of(2000,1,1,0,0));
            }
        }
    }
    @Test void giveawayDatabaseConstraintsPreventDuplicateActivePendingAndInvalidTerminalAudit() throws Exception {
        var s=giveawayScenario(); var first=giftRequest(s,s.first()); var other=giftRequest(s,s.second());
        try(var c=DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            c.setAutoCommit(false);
            String insert="INSERT INTO giveaway_histories(user_book_id,giver_id,receiver_id,receiver_location_id,status,requested_at,version) VALUES("+s.book()+","+s.owner()+","+s.first()+","+first.receiverLocationId()+",'REQUESTED',now(),0)";
            var pending=c.setSavepoint();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> q.execute(insert)).isInstanceOf(java.sql.SQLException.class).extracting("SQLState").isEqualTo("23505");
            c.rollback(pending);
            q.execute("UPDATE giveaway_histories SET status='APPROVED',approved_at=requested_at WHERE id="+first.id());
            var active=c.setSavepoint();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> q.execute("UPDATE giveaway_histories SET status='APPROVED',approved_at=requested_at WHERE id="+other.id()))
                    .isInstanceOf(java.sql.SQLException.class).extracting("SQLState").isEqualTo("23505");
            c.rollback(active);
            var audit=c.setSavepoint();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> q.execute("UPDATE giveaway_histories SET status='CANCELED',processed_at=now(),processed_by_id=NULL WHERE id="+other.id()))
                    .isInstanceOf(java.sql.SQLException.class).extracting("SQLState").isEqualTo("23514");
            c.rollback(audit);
            var giverCancel=c.setSavepoint();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> q.execute("UPDATE giveaway_histories SET status='CANCELED',processed_at=now(),processed_by_id=giver_id WHERE id="+other.id()))
                    .isInstanceOf(java.sql.SQLException.class).extracting("SQLState").isEqualTo("23514");
            c.rollback(giverCancel); c.rollback();
        }
    }
    @Test void expiredApprovalIsRejectedAndExpiryIsCommitted() {
        var s=scenario();
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        testClock.set(START.plus(Duration.ofDays(3)));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> act(s,s.owner(),s.first(),
                com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.APPROVE_LOAN))
                .isInstanceOf(com.social.bookshare.service.LoanConflictException.class);
        assertThat(applications.findAll().stream().filter(a->a.getUserBook().getId().equals(s.book())).toList())
                .extracting(LoanApplication::getStatus).containsExactly(LoanApplication.Status.EXPIRED);
        assertThat(histories.findLoanHistoryApproved(s.book(),s.first())).isEmpty();
    }
    @Test void expiredApplicationCanBeReplacedWithoutUniqueConflict() {
        var s=scenario();
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        testClock.set(START.plus(Duration.ofDays(3)));
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        var rows=applications.findAll().stream().filter(a->a.getUserBook().getId().equals(s.book())).toList();
        assertThat(rows).extracting(LoanApplication::getStatus).containsExactlyInAnyOrder(LoanApplication.Status.EXPIRED,LoanApplication.Status.REQUESTED);
    }
    @Test void expirySweepIsInclusiveAndRepeatable() {
        var s=scenario();
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        testClock.set(START.plus(Duration.ofDays(3)).minusNanos(1));
        assertThat(sweep.runBatch()).isZero();
        testClock.set(START.plus(Duration.ofDays(3)));
        assertThat(sweep.runBatch()).isEqualTo(1);
        assertThat(sweep.runBatch()).isZero();
    }
    @Test void simultaneousApprovalsProduceOneActiveContract() throws Exception {
        var s=scenario();
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        act(s,s.second(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var ready=new java.util.concurrent.CountDownLatch(2); var go=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Boolean> first=() -> approveTogether(s,s.first(),ready,go);
            java.util.concurrent.Callable<Boolean> second=() -> approveTogether(s,s.second(),ready,go);
            var a=executor.submit(first); var b=executor.submit(second);
            assertThat(ready.await(10,TimeUnit.SECONDS)).isTrue(); go.countDown();
            assertThat(java.util.List.of(a.get(30,TimeUnit.SECONDS),b.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }
        assertThat(applications.findAll().stream().filter(a->a.getUserBook().getId().equals(s.book())).toList())
                .extracting(LoanApplication::getStatus).containsExactlyInAnyOrder(LoanApplication.Status.APPROVED,LoanApplication.Status.REJECTED);
        assertThat(histories.findAll().stream().filter(h->h.getUserBook().getId().equals(s.book())).toList())
                .extracting(LoanHistory::getLoanStatus).containsExactlyInAnyOrder(LoanHistory.LoanStatus.APPROVED,LoanHistory.LoanStatus.PREOCCUPIED);
    }
    boolean approveTogether(Scenario s,Long target,java.util.concurrent.CountDownLatch ready,java.util.concurrent.CountDownLatch go) throws Exception {
        ready.countDown(); go.await();
        try { act(s,s.owner(),target,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.APPROVE_LOAN); return true; }
        catch(com.social.bookshare.service.LoanConflictException conflict) { return false; }
    }
    @Test void expiryAndApprovalRaceCannotApproveExpiredApplication() throws Exception {
        var s=scenario();
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        testClock.set(START.plus(Duration.ofDays(3)));
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var ready=new java.util.concurrent.CountDownLatch(2); var go=new java.util.concurrent.CountDownLatch(1);
            var approval=executor.submit(() -> approveTogether(s,s.first(),ready,go));
            var expiration=executor.submit(() -> { ready.countDown(); go.await(); return expiry.expireBook(s.book()); });
            assertThat(ready.await(10,TimeUnit.SECONDS)).isTrue(); go.countDown();
            assertThat(approval.get(30,TimeUnit.SECONDS)).isFalse(); expiration.get(30,TimeUnit.SECONDS);
        }
        assertThat(histories.findLoanHistoryApproved(s.book(),s.first())).isEmpty();
        assertThat(applications.findAll().stream().filter(a->a.getUserBook().getId().equals(s.book())).toList())
                .extracting(LoanApplication::getStatus).containsExactly(LoanApplication.Status.EXPIRED);
    }
    @Test void rollbackDoesNotSendNotificationAndDeliveryFailureDoesNotUndoCommit() {
        var s=scenario();
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
                    throw new IllegalStateException("force rollback");
                })).isInstanceOf(IllegalStateException.class);
        org.mockito.Mockito.verify(notifications,org.mockito.Mockito.never()).sendNotification(org.mockito.ArgumentMatchers.any());
        assertThat(outbox.findAll()).isEmpty();
        org.mockito.Mockito.doThrow(new IllegalStateException("test delivery failure")).when(notifications).sendNotification(org.mockito.ArgumentMatchers.any());
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        assertThat(outbox.findAll()).hasSize(1);
        String eventId=outbox.findAll().getFirst().getId();
        assertThat(dispatcher.dispatchBatch()).isZero();
        var failed=outbox.findById(eventId).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(NotificationOutbox.Status.PENDING);
        assertThat(failed.getAttempts()).isEqualTo(1);
        assertThat(dispatcher.dispatchBatch()).isZero();
        testClock.set(failed.getNextAttemptAt());
        org.mockito.Mockito.doCallRealMethod().when(notifications).sendNotification(org.mockito.ArgumentMatchers.any());
        assertThat(dispatcher.dispatchBatch()).isEqualTo(1);
        var sent=outbox.findById(eventId).orElseThrow();
        assertThat(sent.getStatus()).isEqualTo(NotificationOutbox.Status.SENT);
        assertThat(sent.getAttempts()).isEqualTo(2);
        assertThat(payloadCodec.decode(sent.getPayload()).getEventId()).isEqualTo(eventId);
        assertThat(dispatcher.dispatchBatch()).isZero();
        assertThat(applications.findAll().stream().filter(a->a.getUserBook().getId().equals(s.book())).toList()).hasSize(1);
    }

    @Test void notificationMessageCanBeReceivedThroughRealRedisPubSub() throws Exception {
        var topic=redisson.getTopic("USER_NOTIFICATIONS");
        var received=new java.util.concurrent.atomic.AtomicReference<com.social.bookshare.dto.NotificationMessage>();
        var latch=new java.util.concurrent.CountDownLatch(1);
        int listener=topic.addListener(com.social.bookshare.dto.NotificationMessage.class, (channel,message) -> {
            if (Long.valueOf(321).equals(message.getReceiverId())) {
                received.set(message); latch.countDown();
            }
        });
        try {
            notifications.sendNotification(com.social.bookshare.dto.NotificationMessage.builder().receiverId(321L)
                    .type("LOAN:REQUEST").content(java.util.Map.of("title","fixture"))
                    .timestamp(java.time.LocalDateTime.of(2026,12,19,9,0)).build());
            assertThat(latch.await(10,TimeUnit.SECONDS)).isTrue();
            assertThat(received.get().getReceiverId()).isEqualTo(321L);
            assertThat(received.get().getType()).isEqualTo("LOAN:REQUEST");
            assertThat(received.get().getContent()).containsEntry("title","fixture");
        } finally { topic.removeListener(listener); }
    }
    @Test void twoOutboxWorkersDoNotPublishAnAlreadyAcknowledgedEventAgain() throws Exception {
        var s=scenario();
        act(s,s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.REQUEST_LOAN);
        String id=outbox.findAll().getFirst().getId();
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var ready=new java.util.concurrent.CountDownLatch(2); var go=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Boolean> task=() -> { ready.countDown(); go.await(); return delivery.deliver(id); };
            var first=executor.submit(task); var second=executor.submit(task);
            assertThat(ready.await(10,TimeUnit.SECONDS)).isTrue(); go.countDown();
            assertThat(java.util.List.of(first.get(30,TimeUnit.SECONDS),second.get(30,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true,false);
        }
        org.mockito.Mockito.verify(notifications,org.mockito.Mockito.times(1)).sendNotification(org.mockito.ArgumentMatchers.any());
        assertThat(outbox.findById(id).orElseThrow().getStatus()).isEqualTo(NotificationOutbox.Status.SENT);
        assertThat(delivery.deliver(id)).isFalse();
    }
    @Test
    @Transactional
    void queryPermissionsUseHistoricalPartiesAndExpiredReadDoesNotMutateDatabase() {
        var copy=persistCopy(); Long originalOwner=copy.getOwnerId();
        var borrower=entities.find(User.class,persistBorrower());
        var replacement=entities.find(User.class,persistBorrower());
        var application=applications.saveAndFlush(LoanApplication.request(copy,borrower,START));
        var contract=LoanHistory.builder().approvedAt(START).userBook(copy).loaner(borrower).build();
        contract.confirmLoan(java.time.Clock.fixed(START,java.time.ZoneOffset.UTC));
        contract.confirmReturn(java.time.Clock.fixed(START.plusSeconds(1),java.time.ZoneOffset.UTC));
        entities.persist(contract); entities.flush();
        var newLocation=Location.builder().user(replacement).label("replacement").address("fixture")
                .location(geometry.createPoint(127,37)).isActive(true).build();
        entities.persist(newLocation);
        entities.createQuery("update UserBook b set b.owner=:owner,b.location=:location where b.id=:id")
                .setParameter("owner",replacement).setParameter("location",newLocation).setParameter("id",copy.getId()).executeUpdate();
        entities.clear(); testClock.set(START.plus(Duration.ofDays(3)));
        var view=queries.application(originalOwner,application.getId());
        assertThat(view.status()).isEqualTo(LoanApplication.Status.EXPIRED);
        assertThat(applications.findById(application.getId()).orElseThrow().getStatus()).isEqualTo(LoanApplication.Status.REQUESTED);
        assertThat(queries.applications(originalOwner,null,0,20).totalElements()).isEqualTo(1);
        assertThat(queries.applications(replacement.getId(),null,0,20).totalElements()).isZero();
        assertThat(queries.contract(originalOwner,contract.getId()).ownerId()).isEqualTo(originalOwner);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> queries.application(replacement.getId(),application.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> queries.contract(replacement.getId(),contract.getId()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(queries.contracts(borrower.getId(),null,0,20).totalElements()).isEqualTo(1);
    }

    @Test
    @Transactional
    void registrationPolicySurvivesRealRedisRoundTrip() {
        UserBook copy = persistCopy();
        var request = new com.social.bookshare.dto.request.BookRegisterRequest(
                copy.getIsbn13(), null, (short)1, null, null, null, null, "policy fixture",
                0, 0, "home", null, "AVAILABLE");
        request.setShareType(ShareType.GIVEAWAY);
        request.setUserLat(null); request.setUserLon(null);
        request.setLoanPeriodDays(null);
        userBookService.requestBookRegistration(copy.getOwnerId(), request);
        userBookService.confirmBookRegistration(copy.getOwnerId(), true);
        entities.flush();
        var stored = entities.createQuery("select b from UserBook b where b.owner.id=:owner and b.shareType=:type", UserBook.class)
                .setParameter("owner", copy.getOwnerId()).setParameter("type", ShareType.GIVEAWAY).getSingleResult();
        assertThat(stored.getLoanPeriodDays()).isNull();
    }

    @Test
    @Transactional
    void contractSnapshotsOwnerAndPeriodAndPersistsUtcDueDate() {
        UserBook copy = persistCopy();
        User borrower = User.builder().email("borrower@example.test").name("borrower")
                .password("fixture").role(User.Role.USER).encryptionSalt(new byte[16]).build();
        entities.persist(borrower);
        var history = LoanHistory.builder().approvedAt(START).userBook(copy).loaner(borrower).build();
        entities.persist(history); entities.flush();
        assertThat(histories.findLoanHistoryApproved(copy.getId(), borrower.getId())).isPresent();
        copy.approveLoan(); copy.confirmLoan();
        var start = java.time.Instant.parse("2026-12-19T00:00:00Z");
        history.confirmLoan(java.time.Clock.fixed(start, java.time.ZoneOffset.UTC));
        entities.flush(); entities.clear();
        var stored = histories.findCurrentLoan(copy.getId(), borrower.getId()).orElseThrow();
        assertThat(stored.getLoanDate()).isEqualTo(start);
        assertThat(stored.getDueDate()).isEqualTo(start.plus(Duration.ofDays(14)));
        assertThat(stored.getLoanDays()).isEqualTo(14);
        assertThat(stored.getOwner().getId()).isEqualTo(copy.getOwnerId());
        assertThat(histories.findLoanHistoryApproved(copy.getId(), borrower.getId())).isEmpty();
        stored.confirmReturn(java.time.Clock.fixed(start.plusSeconds(1), java.time.ZoneOffset.UTC));
        entities.flush();
        assertThat(histories.findCurrentLoan(copy.getId(), borrower.getId())).isEmpty();
    }

    @Test
    void migrationRefusesUnclassifiedLegacyBooksAndPreservesRows() throws Exception {
        String database = "legacy_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                var query = c.createStatement()) { query.execute("CREATE DATABASE " + database); }
        String url = "jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/"+database;
        org.flywaydb.core.Flyway.configure().dataSource(url, postgres.getUsername(), postgres.getPassword())
                .target("2").load().migrate();
        try (var c = DriverManager.getConnection(url, postgres.getUsername(), postgres.getPassword()); var q=c.createStatement()) {
            q.execute("INSERT INTO users(id,email,name,password,role,is_tfa_enabled,encryption_salt) VALUES(1,'legacy@example.test','legacy','fixture','USER',false,'AA==')");
            q.execute("INSERT INTO books(id,isbn13,title,volume,class_nm,author,publisher) VALUES(1,'9781234567897','legacy',1,'LITERATURE','author','publisher')");
            q.execute("INSERT INTO user_locations(id,user_id,address,location,is_active) VALUES(1,1,'fixture',ST_SetSRID(ST_MakePoint(127,37),4326),true)");
            q.execute("INSERT INTO user_books(id,owner_id,location_id,book_id,status) VALUES(1,1,1,1,'AVAILABLE')");
            var migration = org.flywaydb.core.Flyway.configure().dataSource(url, postgres.getUsername(), postgres.getPassword()).load();
            org.assertj.core.api.Assertions.assertThatThrownBy(migration::migrate)
                    .hasMessageContaining("explicit sharing-policy");
            try (var rows=q.executeQuery("SELECT count(*) FROM user_books")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isEqualTo(1);
            }
            try (var rows=q.executeQuery("SELECT count(*) FROM information_schema.columns WHERE table_name='user_books' AND column_name='share_type'")) {
                assertThat(rows.next()).isTrue(); assertThat(rows.getInt(1)).isZero();
            }
        }
    }
    @Test void outboxMigrationPreservesExistingApplicationsAndBackfillsOwner() throws Exception {
        String database="upgrade_"+UUID.randomUUID().toString().replace("-","");
        try(var c=DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            q.execute("CREATE DATABASE "+database);
        }
        String url="jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/"+database;
        org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("3").load().migrate();
        try(var c=DriverManager.getConnection(url,postgres.getUsername(),postgres.getPassword());var q=c.createStatement()) {
            q.execute("INSERT INTO users(id,email,name,password,role,is_tfa_enabled,encryption_salt) VALUES(1,'owner@example.test','owner','fixture','USER',false,'AA=='),(2,'borrower@example.test','borrower','fixture','USER',false,'AA==')");
            q.execute("INSERT INTO books(id,isbn13,title,volume,class_nm,author,publisher) VALUES(1,'9781234567897','fixture',1,'LITERATURE','author','publisher')");
            q.execute("INSERT INTO user_locations(id,user_id,address,location,is_active) VALUES(1,1,'fixture',ST_SetSRID(ST_MakePoint(127,37),4326),true)");
            q.execute("INSERT INTO user_books(id,owner_id,location_id,book_id,status,share_type,loan_period_days) VALUES(1,1,1,1,'AVAILABLE','RENT',14)");
            q.execute("INSERT INTO loan_applications(id,user_book_id,applicant_id,status,requested_at,expires_at,version) VALUES(1,1,2,'REQUESTED','2026-12-19 00:00:00+00','2026-12-22 00:00:00+00',0)");
            var migration=org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("4").load();
            assertThat(migration.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(migration.migrate().migrationsExecuted).isZero();
            try(var rows=q.executeQuery("SELECT id,owner_id,applicant_id,status FROM loan_applications")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong("owner_id")).isEqualTo(1);
                assertThat(rows.getLong("applicant_id")).isEqualTo(2);
                assertThat(rows.getString("status")).isEqualTo("REQUESTED");
                assertThat(rows.next()).isFalse();
            }
        }
    }

    @Test
    void repeatedMigrationPreservesExistingRows() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        try (var c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
            try (var insert = c.prepareStatement("INSERT INTO users(email,name,password,role,is_tfa_enabled,encryption_salt) VALUES (?, ?, 'test-only', 'USER', false, 'AA==')")) {
                insert.setString(1, email);
                insert.setString(2, email);
                insert.executeUpdate();
            }
            try {
                flyway.validate();
                assertThat(flyway.migrate().migrationsExecuted).isZero();
                try (var select = c.prepareStatement("SELECT email FROM users WHERE email=?")) {
                    select.setString(1, email);
                    try (var rows = select.executeQuery()) {
                        assertThat(rows.next()).isTrue();
                        assertThat(rows.getString(1)).isEqualTo(email);
                    }
                }
            } finally {
                try (var delete = c.prepareStatement("DELETE FROM users WHERE email=?")) {
                    delete.setString(1, email);
                    delete.executeUpdate();
                }
            }
        }
    }

    @Test
    void unmanagedExistingSchemaIsRejectedWithoutDeletingData() throws Exception {
        String schema = "legacy_probe_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                var query = c.createStatement()) {
            query.execute("CREATE SCHEMA " + schema);
            query.execute("CREATE TABLE " + schema + ".marker(id integer PRIMARY KEY)");
            query.execute("INSERT INTO " + schema + ".marker VALUES (1)");
            var unmanaged = org.flywaydb.core.Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .schemas(schema).defaultSchema(schema).baselineOnMigrate(false).cleanDisabled(true).load();
            org.assertj.core.api.Assertions.assertThatThrownBy(unmanaged::migrate)
                    .isInstanceOf(org.flywaydb.core.api.FlywayException.class);
            try (var rows = query.executeQuery("SELECT id FROM " + schema + ".marker")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isEqualTo(1);
            }
        }
    }

    @Test
    void databaseSupportsPostgisAndTransactionalDdlRollback() throws Exception {
        try (var c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
            try (var q = c.createStatement(); var rows = q.executeQuery("SELECT PostGIS_Version()")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).startsWith("3.7");
            }
            c.setAutoCommit(false);
            try (var q = c.createStatement()) {
                q.execute("CREATE TABLE integration_rollback_probe (id integer PRIMARY KEY)");
            }
            c.rollback();
            try (var q = c.createStatement(); var rows = q.executeQuery("SELECT to_regclass('integration_rollback_probe')")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isNull();
            }
        }
    }

    private UserBook persistCopy() {
        String fixtureKey=UUID.randomUUID().toString();
        User owner = User.builder().email(fixtureKey+"@example.test").name(fixtureKey)
                .password("test-only").role(User.Role.USER).encryptionSalt(new byte[16]).build();
        entities.persist(owner);
        Book book = Book.builder().isbn13(String.format("978%010d",java.util.concurrent.ThreadLocalRandom.current().nextLong(10_000_000_000L))).title("Fixture").volume((short) 1)
                .className(Book.Kdc.LITERATURE).author("Author").publisher("Publisher")
                .imageURL("https://example.test/image").build();
        entities.persist(book);
        Location location = Location.builder().user(owner).label("home").address("test-only")
                .location(geometry.createPoint(127, 37)).isActive(true).build();
        entities.persist(location);
        UserBook copy = UserBook.builder().shareType(com.social.bookshare.domain.ShareType.RENT).loanPeriodDays(14).owner(owner).book(book).location(location)
                .handoffPlace(HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"Public pickup","public-only",37d,127d,null)).status(UserBook.Status.AVAILABLE).build();
        entities.persist(copy);
        entities.flush();
        return copy;
    }

    @Test
    @Transactional
    void nativeSpatialSearchUsesBookRelationAndFiltersUnavailableBooks() {
        UserBook copy = persistCopy();
        Book book = copy.getBook();
        var results = books.findPrivateBookLocationsWithDistance(book.getIsbn13(), geometry.createPoint(127, 37), 5);
        assertThat(results).hasSize(1);
        assertThat(results.getFirst().getDistance()).isCloseTo(0.0, org.assertj.core.data.Offset.offset(0.001));
        copy.approveLoan();
        entities.flush();
        assertThat(books.findPrivateBookLocationsWithDistance(book.getIsbn13(), geometry.createPoint(127, 37), 5)).isEmpty();
    }

    @Test
    @Transactional
    void loanApplicationPersistsUtcDeadlineAndCanBeExpired() {
        UserBook copy = persistCopy();
        var now = java.time.Instant.parse("2026-12-19T00:00:00Z");
        var application = applications.saveAndFlush(LoanApplication.request(copy, copy.getOwner(), now));
        Long id = application.getId();
        entities.clear();
        var stored = applications.findByIdForUpdate(id).orElseThrow();
        assertThat(stored.getRequestedAt()).isEqualTo(now);
        assertThat(stored.getExpiresAt()).isEqualTo(now.plus(Duration.ofDays(3)));
        assertThat(applications.findByStatusAndExpiresAtLessThanEqual(LoanApplication.Status.REQUESTED,
                stored.getExpiresAt().minusSeconds(1))).isEmpty();
        assertThat(applications.findByStatusAndExpiresAtLessThanEqual(LoanApplication.Status.REQUESTED,
                stored.getExpiresAt())).extracting(LoanApplication::getId).containsExactly(id);
        assertThat(stored.expire(stored.getExpiresAt())).isTrue();
        applications.flush();
        entities.clear();
        assertThat(applications.findById(id).orElseThrow().getStatus()).isEqualTo(LoanApplication.Status.EXPIRED);
    }

    @Test
    @Transactional
    void databaseRejectsDuplicatePendingApplication() {
        UserBook copy = persistCopy();
        var application = applications.saveAndFlush(LoanApplication.request(copy, copy.getOwner(),
                java.time.Instant.parse("2026-12-19T00:00:00Z")));
        entities.unwrap(org.hibernate.Session.class).doWork(connection -> {
            var savepoint = connection.setSavepoint();
            try (var insert = connection.prepareStatement("INSERT INTO loan_applications(user_book_id,applicant_id,status,requested_at,expires_at,version,owner_id) SELECT user_book_id,applicant_id,status,requested_at,expires_at,0,owner_id FROM loan_applications WHERE id=?")) {
                insert.setLong(1, application.getId());
                try {
                    insert.executeUpdate();
                    org.assertj.core.api.Assertions.fail("Duplicate pending application was accepted");
                } catch (java.sql.SQLException error) {
                    assertThat(error.getSQLState()).isEqualTo("23505");
                } finally {
                    connection.rollback(savepoint);
                }
            }
        });
    }

    @Test
    void redisStoresValuesWithTtlAndProvidesExclusiveLocks() throws Exception {
        String key = "integration:" + UUID.randomUUID();
        var bucket = redisson.<String>getBucket(key);
        var lock = redisson.getLock(key + ":lock");
        try {
            bucket.set("payload", Duration.ofSeconds(30));
            assertThat(bucket.get()).isEqualTo("payload");
            assertThat(bucket.remainTimeToLive()).isBetween(1L, 30_000L);
            assertThat(lock.tryLock(1, 10, TimeUnit.SECONDS)).isTrue();
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                assertThat(executor.submit(() -> lock.tryLock(100, 1000, TimeUnit.MILLISECONDS)).get()).isFalse();
            }
        } finally {
            if (lock.isHeldByCurrentThread()) lock.unlock();
            bucket.delete();
        }
    }

    @Test void v8KeepsStoragePrivateAndSearchUsesHandoffCoordinates() {
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            var copy=persistCopy(); var isbn=copy.getIsbn13();
            // The test storage is at 37,127; handoff is intentionally far away.
            copy.changeHandoffPlace(HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"station","public-only",38d,128d,null)); entities.flush();
            var result=books.findPrivateBookLocationsWithDistance(isbn,geometry.createPoint(128,38),5).getFirst();
            assertThat(result.getDistance()).isZero(); assertThat(result.getHandoffAddress()).isEqualTo("public-only");
            var source=new SavedPlace(entities.getReference(User.class,copy.getOwnerId()),HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"private source","private-must-disappear",37.561234,126.981234,null));
            entities.persist(source); copy.linkHandoffSource(source);
            copy.changeHandoffPlace(HandoffPlace.of(HandoffPlace.Visibility.AREA,"region","private-must-disappear",37.561234,126.981234,null)); entities.flush(); entities.clear();
            var area=books.findPrivateBookLocationsWithDistance(isbn,geometry.createPoint(127,37),5).getFirst();
            assertThat(area.getHandoffAddress()).isNull(); assertThat(area.getHandoffLat()).isNotEqualTo(37.561234);
        });
    }
    @Test void meetingRevisionAndCancellationAreSerializedAgainstPickup() throws Exception {
        var s=scenario(); Long id=pickupApproval(s);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> loans.processAction(s.book(),s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_LOAN,null)).isInstanceOf(com.social.bookshare.service.LoanConflictException.class);
        var proposed=transactionLocations.proposeLoan(s.owner(),id,"station","public-only",37.5,127.5);
        transactionLocations.confirmLoan(s.first(),id,proposed.revision());
        var changed=transactionLocations.proposeLoan(s.owner(),id,"library","changed-public",37.6,127.6);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> transactionLocations.confirmLoan(s.first(),id,proposed.revision())).isInstanceOf(com.social.bookshare.service.LoanConflictException.class);
        transactionLocations.confirmLoan(s.first(),id,changed.revision());
        var results=race(() -> transactionLocations.cancelLoan(s.first(),id),() -> loans.processAction(s.book(),s.first(),null,com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction.CONFIRM_LOAN,null));
        assertThat(results).containsExactlyInAnyOrder(true,false);
        var state=queries.contract(s.first(),id).status(); assertThat(state).isIn(LoanHistory.LoanStatus.CANCELED,LoanHistory.LoanStatus.LOANED);
        if(state==LoanHistory.LoanStatus.CANCELED) org.assertj.core.api.Assertions.assertThatThrownBy(() -> transactionLocations.loan(s.first(),id)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test void v10AndV11PreserveStorageAndRequireExactLegacyRepair() throws Exception {
        String database="catalog_"+UUID.randomUUID().toString().replace("-","");
        try(var c=DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());var q=c.createStatement()){q.execute("CREATE DATABASE "+database);}
        String url="jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/"+database;
        org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).target("9").load().migrate();
        try(var c=DriverManager.getConnection(url,postgres.getUsername(),postgres.getPassword());var q=c.createStatement()){
            q.execute("INSERT INTO users(id,email,name,password,role,is_tfa_enabled,encryption_salt) VALUES(1,'catalog@example.test','catalog','fixture','USER',false,'AA==')");
            q.execute("INSERT INTO books(id,isbn13,title,volume,class_nm,author,publisher) VALUES(1,'9781234567897','legacy',1,'LITERATURE','author','publisher')");
            q.execute("INSERT INTO user_locations(id,user_id,label,address,location,is_active) VALUES(1,1,'private home','private-address',ST_SetSRID(ST_MakePoint(127,37),4326),true),(2,1,'other floor','other-address',ST_SetSRID(ST_MakePoint(127,37),4326),true)");
            q.execute("INSERT INTO user_books(id,owner_id,location_id,book_id,status,share_type,loan_period_days) VALUES(1,1,2,1,'AVAILABLE','RENT',14)");
            q.execute("INSERT INTO saved_places(user_id,handoff_visibility,handoff_label,handoff_address,handoff_lat,handoff_lon) VALUES(1,'PUBLIC','saved alias','private-address',37,127),(1,'AREA','region',null,37.575,126.975)");
            var migration=org.flywaydb.core.Flyway.configure().dataSource(url,postgres.getUsername(),postgres.getPassword()).load();
            assertThat(migration.migrate().migrationsExecuted).isEqualTo(2); assertThat(migration.migrate().migrationsExecuted).isZero();
            try(var rows=q.executeQuery("SELECT is_active,handoff_lat,handoff_address FROM saved_places WHERE handoff_visibility='AREA'")){rows.next();assertThat(rows.getBoolean(1)).isFalse();assertThat(rows.getDouble(2)).isEqualTo(37.575);assertThat(rows.getString(3)).isNull();}
            try(var rows=q.executeQuery("SELECT count(*),count(storage_location_id) FROM saved_places")){rows.next();assertThat(rows.getInt(1)).isEqualTo(3);assertThat(rows.getInt(2)).isEqualTo(2);}
            try(var rows=q.executeQuery("SELECT location_id,handoff_visibility FROM user_books WHERE id=1")){rows.next();assertThat(rows.getLong(1)).isEqualTo(2);assertThat(rows.getString(2)).isNull();}
            try(var rows=q.executeQuery("SELECT handoff_label,storage_location_id FROM saved_places WHERE id=1")){rows.next();assertThat(rows.getString(1)).isEqualTo("saved alias");assertThat(rows.getLong(2)).isEqualTo(1);}
        }
    }
}
