package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class LoanApplicationTest {
    private final Instant requested = Instant.parse("2026-12-19T00:00:00Z");
    private LoanApplication application() {
        return LoanApplication.request(UserBook.builder().shareType(com.social.bookshare.domain.ShareType.RENT).loanPeriodDays(14).build(), User.builder().build(), requested);
    }

    @Test void requestHasExplicitThreeDayDeadline() {
        var application = application();
        assertThat(application.getExpiresAt()).isEqualTo(requested.plus(Duration.ofDays(3)));
        assertThat(application.getStatus()).isEqualTo(LoanApplication.Status.REQUESTED);
        assertThat(application.getProcessedAt()).isNull();
    }
    @Test void approvalBeforeDeadlineSucceeds() {
        var application = application();
        Instant now = application.getExpiresAt().minusNanos(1);
        application.approve(now);
        assertThat(application.getStatus()).isEqualTo(LoanApplication.Status.APPROVED);
        assertThat(application.getProcessedAt()).isEqualTo(now);
        assertThat(application.expire(now.plusSeconds(1))).isFalse();
    }
    @Test void approvalAtDeadlineFailsWithoutChangingState() {
        var application = application();
        assertThatIllegalStateException().isThrownBy(() -> application.approve(application.getExpiresAt()));
        assertThat(application.getStatus()).isEqualTo(LoanApplication.Status.REQUESTED);
        assertThat(application.getProcessedAt()).isNull();
    }
    @Test void expiryIsInclusiveAndIdempotent() {
        var application = application();
        assertThat(application.expire(application.getExpiresAt().minusNanos(1))).isFalse();
        assertThat(application.expire(application.getExpiresAt())).isTrue();
        assertThat(application.getStatus()).isEqualTo(LoanApplication.Status.EXPIRED);
        assertThat(application.expire(application.getExpiresAt().plusSeconds(1))).isFalse();
        assertThatIllegalStateException().isThrownBy(() -> application.approve(application.getExpiresAt().plusSeconds(1)));
    }
    @Test void cancellationIsTerminal() {
        var application = application();
        application.cancel(requested.plusSeconds(1));
        assertThat(application.getStatus()).isEqualTo(LoanApplication.Status.CANCELED);
        assertThatIllegalStateException().isThrownBy(() -> application.approve(requested.plusSeconds(2)));
    }
    @Test void rejectionIsTerminal() {
        var application = application();
        application.reject(requested.plusSeconds(1));
        assertThat(application.getStatus()).isEqualTo(LoanApplication.Status.REJECTED);
        assertThatIllegalStateException().isThrownBy(() -> application.cancel(requested.plusSeconds(2)));
    }
    @Test void processingBeforeRequestTimeIsRejected() {
        var application = application();
        assertThatIllegalStateException().isThrownBy(() -> application.approve(requested.minusSeconds(1)));
    }
}
