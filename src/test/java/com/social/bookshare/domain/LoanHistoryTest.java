package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import org.junit.jupiter.api.Test;

class LoanHistoryTest {
    private final Instant start = Instant.parse("2026-12-19T00:00:00Z");
    private Clock at(Instant time) { return Clock.fixed(time, ZoneOffset.UTC); }
    private UserBook book() {
        return UserBook.builder().owner(User.builder().id(1L).build())
                .shareType(ShareType.RENT).loanPeriodDays(30).build();
    }
    @Test void snapshotsOwnerPeriodAtConfirmationAndUsesUtc() {
        var book = book();
        var history = LoanHistory.builder().approvedAt(start).userBook(book).loanDays(1).build();
        book.changeSharingPolicy(ShareType.RENT, 7);
        history.confirmLoan(at(start));
        assertThat(history.getLoanDate()).isEqualTo(start);
        assertThat(history.getLoanDays()).isEqualTo(7);
        assertThat(history.getDueDate()).isEqualTo(start.plus(Duration.ofDays(7)));
        assertThat(history.getOwner().getId()).isEqualTo(1L);
        assertThat(history.getExtensionCount()).isZero();
        book.changeSharingPolicy(ShareType.RENT, 14);
        assertThat(history.getLoanDays()).isEqualTo(7);
    }
    @Test void overdueBoundaryIsInclusiveAndReturnedContractIsNotOverdue() {
        var history = LoanHistory.builder().approvedAt(start).userBook(book()).build();
        assertThat(history.isOverdue(at(start))).isFalse();
        history.confirmLoan(at(start));
        assertThat(history.isOverdue(at(history.getDueDate().minusNanos(1)))).isFalse();
        assertThat(history.isOverdue(at(history.getDueDate()))).isTrue();
        history.confirmReturn(at(history.getDueDate().plusSeconds(1)));
        assertThat(history.getReturnDate()).isEqualTo(history.getDueDate().plusSeconds(1));
        assertThat(history.isOverdue(at(history.getDueDate().plusSeconds(2)))).isFalse();
    }
    @Test void duplicateConfirmationAndReturnAreRejected() {
        var history = LoanHistory.builder().approvedAt(start).userBook(book()).build();
        history.confirmLoan(at(start));
        assertThatIllegalStateException().isThrownBy(() -> history.confirmLoan(at(start.plusSeconds(1))));
        assertThatIllegalStateException().isThrownBy(() -> history.confirmReturn(at(start.minusSeconds(1))));
        history.confirmReturn(at(start.plusSeconds(1)));
        assertThatIllegalStateException().isThrownBy(() -> history.confirmReturn(at(start.plusSeconds(2))));
    }
    @Test void giveawayCannotBecomeLoanContract() {
        var book = UserBook.builder().shareType(ShareType.GIVEAWAY).build();
        var history = LoanHistory.builder().approvedAt(start).userBook(book).build();
        assertThatIllegalStateException().isThrownBy(() -> history.confirmLoan(at(start)));
    }
}
