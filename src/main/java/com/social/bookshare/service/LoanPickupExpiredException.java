package com.social.bookshare.service;

public class LoanPickupExpiredException extends LoanConflictException {
    public LoanPickupExpiredException() { super("Pickup confirmation deadline has passed"); }
}
