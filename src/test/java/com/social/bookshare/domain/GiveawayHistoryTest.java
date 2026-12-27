package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class GiveawayHistoryTest {
    final Instant now=Instant.parse("2026-12-19T00:00:00Z");
    final User giver=User.builder().id(1L).build();
    final User receiver=User.builder().id(2L).build();
    final Location source=Location.builder().id(1L).user(giver).isActive(true).build();
    final Location target=Location.builder().id(2L).user(receiver).isActive(true).build();
    final Book metadata=Book.builder().isbn13("9781234567897").title("fixture").build();
    UserBook book() { return UserBook.builder().id(1L).owner(giver).location(source).book(metadata).shareType(ShareType.GIVEAWAY).build(); }
    GiveawayHistory request(UserBook book) { return GiveawayHistory.request(book,receiver,target,"Please",now); }
    @Test void completeTransfersSameBookAndLocationOnlyAfterDeliveryAndKeepsParties() {
        var book=book(); var history=request(book);
        assertThat(book.getStatus()).isEqualTo(UserBook.Status.AVAILABLE);
        assertThatIllegalStateException().isThrownBy(() -> history.complete(now));
        history.approve(now);
        assertThat(book.getOwner()).isSameAs(giver); assertThat(book.getStatus()).isEqualTo(UserBook.Status.PENDING_GIVEAWAY);
        assertThatIllegalStateException().isThrownBy(() -> history.complete(now));
        history.deliver(now.plusSeconds(1));
        assertThat(book.getOwner()).isSameAs(giver);
        history.complete(now.plusSeconds(2));
        assertThat(book.getId()).isEqualTo(1L); assertThat(book.getBook()).isSameAs(metadata);
        assertThat(book.getOwner()).isSameAs(receiver); assertThat(book.getLocation()).isSameAs(target);
        assertThat(book.getStatus()).isEqualTo(UserBook.Status.HIDDEN); assertThat(book.getLoanPeriodDays()).isNull();
        assertThat(history.getGiver()).isSameAs(giver); assertThat(history.getReceiver()).isSameAs(receiver);
        assertThat(history.getCompletedAt()).isEqualTo(now.plusSeconds(2));
        assertThat(history.getProcessedBy()).isSameAs(receiver);
        assertThatIllegalStateException().isThrownBy(() -> history.complete(now.plusSeconds(3)));
        assertThatIllegalStateException().isThrownBy(() -> history.cancel(receiver,now.plusSeconds(3)));
    }
    @ParameterizedTest @EnumSource(value=GiveawayHistory.Status.class,names={"REJECTED","CANCELED","CLOSED"})
    void pendingTerminalActionsKeepOwnershipAndAreFinal(GiveawayHistory.Status status) {
        var book=book(); var history=request(book);
        switch(status) {
            case REJECTED -> history.reject(now);
            case CANCELED -> history.cancel(receiver,now);
            case CLOSED -> history.close(now);
            default -> throw new AssertionError();
        }
        assertThat(history.getStatus()).isEqualTo(status);
        assertThat(book.getOwner()).isSameAs(giver); assertThat(book.getStatus()).isEqualTo(UserBook.Status.AVAILABLE);
        assertThat(history.getProcessedAt()).isEqualTo(now);
        assertThatIllegalStateException().isThrownBy(() -> history.approve(now));
        assertThatIllegalStateException().isThrownBy(() -> history.cancel(receiver,now));
    }
    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void eitherPartyMayCancelApprovalAndBookBecomesHidden(boolean owner) {
        var book=book(); var history=request(book); history.approve(now);
        history.cancel(owner?giver:receiver,now.plusSeconds(1));
        assertThat(history.getStatus()).isEqualTo(GiveawayHistory.Status.CANCELED);
        assertThat(history.getProcessedBy()).isSameAs(owner?giver:receiver);
        assertThat(book.getStatus()).isEqualTo(UserBook.Status.HIDDEN);
        assertThat(book.getOwner()).isSameAs(giver); assertThat(book.getLocation()).isSameAs(source);
        assertThatIllegalStateException().isThrownBy(() -> request(book));
    }
    @Test void selfRequestInvalidLocationsAndRentAreRejected() {
        var book=book();
        assertThatIllegalStateException().isThrownBy(() -> GiveawayHistory.request(book,giver,source,null,now));
        assertThatIllegalStateException().isThrownBy(() -> GiveawayHistory.request(book,receiver,source,null,now));
        target.updateLocation(null,false);
        assertThatIllegalStateException().isThrownBy(() -> request(book));
        book.changeSharingPolicy(ShareType.RENT,1);
        assertThatIllegalStateException().isThrownBy(book::approveGiveaway);
    }
    @Test void inactiveReceiverLocationBlocksApprovalAndCompletionWithoutPartialChanges() {
        var book=book(); var history=request(book); target.updateLocation(null,false);
        assertThatIllegalStateException().isThrownBy(() -> history.approve(now));
        assertThat(history.getStatus()).isEqualTo(GiveawayHistory.Status.REQUESTED);
        target.updateLocation(null,true); history.approve(now); history.deliver(now);
        target.updateLocation(null,false);
        assertThatIllegalStateException().isThrownBy(() -> history.complete(now));
        assertThat(history.getStatus()).isEqualTo(GiveawayHistory.Status.DELIVERED);
        assertThat(book.getOwner()).isSameAs(giver); assertThat(book.getLocation()).isSameAs(source);
    }
    @Test void deliveryBlocksCancellationAndClockCannotGoBackwards() {
        var book=book(); var history=request(book);
        assertThatIllegalStateException().isThrownBy(() -> history.cancel(giver,now));
        history.approve(now.plusSeconds(1));
        assertThatIllegalStateException().isThrownBy(() -> history.deliver(now));
        assertThatIllegalStateException().isThrownBy(() -> history.cancel(receiver,now));
        history.deliver(now.plusSeconds(2));
        assertThatIllegalStateException().isThrownBy(() -> history.cancel(giver,now.plusSeconds(3)));
        assertThatIllegalStateException().isThrownBy(() -> history.cancel(receiver,now.plusSeconds(3)));
        assertThatIllegalStateException().isThrownBy(() -> history.complete(now));
    }
    @Test void unexpectedGiverAndForeignReceiverLocationCannotTransferOwnership() {
        var book=book(); book.approveGiveaway();
        assertThatIllegalStateException().isThrownBy(() -> book.transferOwnership(receiver,giver,source));
        assertThatIllegalStateException().isThrownBy(() -> book.transferOwnership(giver,receiver,source));
        assertThat(book.getOwner()).isSameAs(giver); assertThat(book.getStatus()).isEqualTo(UserBook.Status.PENDING_GIVEAWAY);
    }
}
