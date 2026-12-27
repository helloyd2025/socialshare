package com.social.bookshare.domain;

/** 공유 방식과 소유자가 정한 최초 대여 기간의 불변 값 객체. */
public record SharingPolicy(ShareType shareType, Integer loanPeriodDays) {
    public SharingPolicy {
        if (shareType == null) {
            throw new IllegalArgumentException("Share type is required");
        }
        if (shareType == ShareType.RENT
                && (loanPeriodDays == null || loanPeriodDays < 1 || loanPeriodDays > 30)) {
            throw new IllegalArgumentException("Rent period must be between 1 and 30 days");
        }
        if (shareType == ShareType.GIVEAWAY && loanPeriodDays != null) {
            throw new IllegalArgumentException("Giveaway must not specify a rent period");
        }
    }
}
