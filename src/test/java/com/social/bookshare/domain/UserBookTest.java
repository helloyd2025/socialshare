package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

class UserBookTest {
    @ParameterizedTest
    @EnumSource(value=UserBook.Status.class, names={"PENDING_LOAN","LOANED","PENDING_RETURN","PENDING_GIVEAWAY"})
    void activeTransactionsBlockPolicyAndLocationChanges(UserBook.Status status) {
        var book = UserBook.builder().shareType(ShareType.RENT).loanPeriodDays(14).status(status).build();
        assertThatIllegalStateException().isThrownBy(() -> book.changeSharingPolicy(ShareType.GIVEAWAY, null));
        assertThatIllegalStateException().isThrownBy(() -> book.updateUserBook(null, "changed", UserBook.Status.HIDDEN));
        assertThat(book.getShareType()).isEqualTo(ShareType.RENT);
        assertThat(book.getLoanPeriodDays()).isEqualTo(14);
    }
    @Test void switchesToGiveawayWithoutPeriodAndBlocksLoanApproval() {
        var book = UserBook.builder().shareType(ShareType.RENT).loanPeriodDays(1).build();
        book.changeSharingPolicy(ShareType.GIVEAWAY, null);
        assertThat(book.getLoanPeriodDays()).isNull();
        assertThatIllegalStateException().isThrownBy(book::approveLoan);
        assertThatIllegalArgumentException().isThrownBy(() -> book.updateUserBook(null, "", UserBook.Status.LOANED));
    }
}
