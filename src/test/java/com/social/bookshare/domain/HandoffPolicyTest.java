package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class HandoffPolicyTest {
    @Test void privateAreaDiscardsExactAddressAndProducesStableBounds() throws Exception {
        var a=HandoffPlace.of(HandoffPlace.Visibility.AREA,"수령 지역","secret-home-address",37.561234,126.981234,"주말");
        var b=HandoffPlace.of(HandoffPlace.Visibility.AREA,"수령 지역","another-home",37.569,126.989,"주말");
        assertThat(a.getAddress()).isNull(); assertThat(a.getLat()).isEqualTo(b.getLat()); assertThat(a.getLon()).isEqualTo(b.getLon());
        assertThat(a.getArea().north()-a.getArea().south()).isCloseTo(.05,within(.000001));
        String json=new tools.jackson.databind.ObjectMapper().writeValueAsString(a);
        assertThat(json).doesNotContain("secret-home-address","37.561234","126.981234");
        assertThat(HandoffPlace.of(HandoffPlace.Visibility.AREA,"edge",null,90d,180d,null).getArea().north()).isLessThanOrEqualTo(90);
    }
    @Test void publicPointRequiresAddressAndInvalidCoordinatesAreRejected() {
        assertThatIllegalArgumentException().isThrownBy(()->HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"station",null,37d,127d,null));
        assertThatIllegalArgumentException().isThrownBy(()->HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"station","public",Double.NaN,127d,null));
        var publicPoint=HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,"station","public",37.5,127.5,null);
        assertThat(publicPoint.getLat()).isEqualTo(37.5); assertThat(publicPoint.getArea()).isNull();
    }
    @Test void venueChangeInvalidatesConfirmationAndOldRevisionCannotBeAccepted() {
        var agreement=new MeetingAgreement(); var now=Instant.parse("2026-12-19T00:00:00Z");
        assertThatIllegalStateException().isThrownBy(()->agreement.confirm(1,now));
        agreement.propose("station","public",37d,127d,now); agreement.confirm(1,now);
        assertThat(agreement.isConfirmed()).isTrue();
        agreement.propose("library","another public",37.5,127.5,now.plusSeconds(1));
        assertThat(agreement.isConfirmed()).isFalse();
        assertThatIllegalStateException().isThrownBy(()->agreement.confirm(1,now.plusSeconds(2)));
        agreement.confirm(2,now.plusSeconds(2)); assertThat(agreement.isConfirmed()).isTrue();
    }
    @Test void cancelBeforePickupReleasesBookAndCannotBeRepeated() {
        var book=UserBook.builder().shareType(ShareType.RENT).loanPeriodDays(14).build(); book.approveLoan();
        var loan=LoanHistory.builder().userBook(book).approvedAt(Instant.now()).build();
        loan.cancelBeforePickup(); assertThat(loan.getLoanStatus()).isEqualTo(LoanHistory.LoanStatus.CANCELED);
        assertThat(book.getStatus()).isEqualTo(UserBook.Status.AVAILABLE);
        assertThatIllegalStateException().isThrownBy(loan::cancelBeforePickup);
    }
}
