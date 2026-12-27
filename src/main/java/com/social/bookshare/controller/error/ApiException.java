package com.social.bookshare.controller.error;

/** Explicit public API status/code; internal exception messages are never copied automatically. */
public class ApiException extends RuntimeException {
    private final int status;
    private final String code;
    public ApiException(int status,String code,String publicMessage) {
        super(publicMessage); this.status=status; this.code=code;
    }
    public static ApiException status(int status) { return new ApiException(status,null,null); }
    public int getStatus() { return status; }
    public String getCode() { return code; }
}
