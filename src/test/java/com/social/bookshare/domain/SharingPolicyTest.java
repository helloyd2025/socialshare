package com.social.bookshare.domain;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class SharingPolicyTest {
    @ParameterizedTest
    @ValueSource(ints = {1, 14, 30})
    void acceptsOwnerConfiguredRentPeriod(int days) {
        assertThat(new SharingPolicy(ShareType.RENT, days).loanPeriodDays()).isEqualTo(days);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {-1, 0, 31})
    void rejectsMissingOrOutOfRangeRentPeriod(Integer days) {
        assertThatIllegalArgumentException().isThrownBy(() -> new SharingPolicy(ShareType.RENT, days));
    }

    @Test
    void acceptsGiveawayWithoutPeriod() {
        assertThat(new SharingPolicy(ShareType.GIVEAWAY, null).loanPeriodDays()).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 30})
    void rejectsGiveawayWithAnyPeriod(int days) {
        assertThatIllegalArgumentException().isThrownBy(() -> new SharingPolicy(ShareType.GIVEAWAY, days));
    }

    @Test
    void requiresExplicitShareType() {
        assertThatIllegalArgumentException().isThrownBy(() -> new SharingPolicy(null, 14));
    }
}
