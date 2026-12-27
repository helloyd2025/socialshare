package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LoanExtensionTest {
    private final Instant start=Instant.parse("2026-12-19T00:00:00Z");
    private LoanHistory loan() {
        var book=UserBook.builder().owner(User.builder().id(1L).build()).shareType(ShareType.RENT).loanPeriodDays(30).build();
        book.approveLoan(); book.confirmLoan();
        var contract=LoanHistory.builder().approvedAt(start).userBook(book).loaner(User.builder().id(2L).build()).build();
        contract.confirmLoan(Clock.fixed(start,ZoneOffset.UTC)); return contract;
    }
    @ParameterizedTest @ValueSource(ints={1,14})
    void approvalAfterDeadlineAddsToOldDueDateAndPreservesOriginalPeriod(int days) {
        var contract=loan(); var due=contract.getDueDate();
        var extension=LoanExtension.request(contract,days,"Please extend",due.minusNanos(1));
        assertThat(contract.getLoanStatus()).isEqualTo(LoanHistory.LoanStatus.LOANED);
        assertThat(contract.getUserBook().getStatus()).isEqualTo(UserBook.Status.LOANED);
        extension.approve(due.plus(Duration.ofDays(2)));
        assertThat(contract.getDueDate()).isEqualTo(due.plus(Duration.ofDays(days)));
        assertThat(contract.getLoanDays()).isEqualTo(30);
        assertThat(contract.getExtensionCount()).isEqualTo(1);
        assertThat(contract.getDueDate()).isBeforeOrEqualTo(start.plus(Duration.ofDays(44)));
        assertThatIllegalStateException().isThrownBy(() -> extension.approve(due.plusSeconds(1)));
        assertThatIllegalStateException().isThrownBy(() -> LoanExtension.request(contract,1,null,start.plusSeconds(1)));
    }
    @ParameterizedTest @ValueSource(ints={0,15})
    void rejectsInvalidDays(int days) {
        var contract=loan();
        assertThatIllegalArgumentException().isThrownBy(() -> LoanExtension.request(contract,days,null,start));
    }
    @ParameterizedTest @ValueSource(longs={0,1})
    void deadlineIsExclusive(long offset) {
        var contract=loan();
        assertThatIllegalStateException().isThrownBy(() -> LoanExtension.request(contract,1,null,contract.getDueDate().plusNanos(offset)));
    }
    @Test void rejectionAndCancellationPreserveDeadlineAndAllowNewRequest() {
        var contract=loan(); var due=contract.getDueDate();
        var first=LoanExtension.request(contract,7,null,start); first.reject(start);
        var second=LoanExtension.request(contract,14,null,start); second.cancel(start);
        assertThat(contract.getDueDate()).isEqualTo(due); assertThat(contract.getExtensionCount()).isZero();
        assertThat(first.getStatus()).isEqualTo(LoanExtension.Status.REJECTED);
        assertThat(second.getStatus()).isEqualTo(LoanExtension.Status.CANCELED);
        assertThatIllegalStateException().isThrownBy(() -> second.reject(start));
        assertThat(LoanExtension.request(contract,1,null,start).getStatus()).isEqualTo(LoanExtension.Status.REQUESTED);
    }
    @Test void pendingReturnAndCompletedReturnBlockApprovalAndNewRequests() {
        var contract=loan(); var extension=LoanExtension.request(contract,7,null,start);
        contract.getUserBook().requestReturn();
        assertThatIllegalStateException().isThrownBy(() -> extension.approve(start));
        assertThatIllegalStateException().isThrownBy(() -> LoanExtension.request(contract,1,null,start));
        contract.confirmReturn(Clock.fixed(start,ZoneOffset.UTC)); contract.getUserBook().confirmReturn();
        assertThatIllegalStateException().isThrownBy(() -> extension.approve(start));
        assertThat(extension.getStatus()).isEqualTo(LoanExtension.Status.REQUESTED);
        assertThat(contract.getExtensionCount()).isZero();
        extension.cancel(start);
    }
    @Test void approvedButUnconfirmedContractCannotRequestExtension() {
        var contract=loan();
        var approved=LoanHistory.builder().approvedAt(start).userBook(contract.getUserBook()).build();
        assertThatIllegalStateException().isThrownBy(() -> LoanExtension.request(approved,7,null,start));
    }
    @Test void processingCannotPrecedeRequestAndCommentsHaveBoundedLength() {
        var contract=loan(); var extension=LoanExtension.request(contract,1,null,start);
        assertThatIllegalStateException().isThrownBy(() -> extension.cancel(start.minusNanos(1)));
        assertThatIllegalArgumentException().isThrownBy(() -> LoanExtension.request(contract,1,"x".repeat(1001),start));
    }
}
