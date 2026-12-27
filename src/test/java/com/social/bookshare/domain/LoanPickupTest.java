package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LoanPickupTest {
    final Instant start=Instant.parse("2026-12-19T00:00:00Z");
    LoanHistory approval() {
        var book=UserBook.builder().owner(User.builder().id(1L).build()).shareType(ShareType.RENT).loanPeriodDays(14).build();
        book.approveLoan();
        return LoanHistory.builder().userBook(book).approvedAt(start).build();
    }
    @ParameterizedTest @ValueSource(longs={-1,0,1})
    void pickupDeadlineIsExclusiveAndExpirationReleasesBook(long nanos) {
        var loan=approval(); Instant now=start.plus(Duration.ofHours(72)).plusNanos(nanos);
        assertThat(loan.getPickupExpiresAt()).isEqualTo(start.plus(Duration.ofHours(72)));
        if(nanos<0) {
            assertThat(loan.expirePickup(now)).isFalse(); loan.getUserBook().confirmLoan();
            loan.confirmLoan(Clock.fixed(now,ZoneOffset.UTC));
            assertThat(loan.getLoanDate()).isEqualTo(now);
            assertThat(loan.expirePickup(now.plus(Duration.ofDays(5)))).isFalse();
        } else {
            assertThatIllegalStateException().isThrownBy(() -> loan.confirmLoan(Clock.fixed(now,ZoneOffset.UTC)));
            assertThat(loan.expirePickup(now)).isTrue(); assertThat(loan.expirePickup(now)).isFalse();
            assertThat(loan.getLoanStatus()).isEqualTo(LoanHistory.LoanStatus.EXPIRED);
            assertThat(loan.getUserBook().getStatus()).isEqualTo(UserBook.Status.AVAILABLE);
            assertThat(loan.getLoanDate()).isNull(); assertThat(loan.getDueDate()).isNull();
        }
    }
    @Test void approvalTimeIsRequiredAndConfirmationCannotPrecedeApproval() {
        assertThatIllegalArgumentException().isThrownBy(() -> LoanHistory.builder().build());
        var loan=approval();
        assertThatIllegalStateException().isThrownBy(() -> loan.confirmLoan(Clock.fixed(start.minusNanos(1),ZoneOffset.UTC)));
    }
}
