package com.social.bookshare.service;

/** 상태 충돌 전에는 만료 정리 외의 상태를 변경하지 않는다. */
public class LoanConflictException extends IllegalStateException {
    public LoanConflictException(String message) { super(message); }
}
