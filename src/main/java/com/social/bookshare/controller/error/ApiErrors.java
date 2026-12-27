package com.social.bookshare.controller.error;

import java.io.IOException;
import java.time.*;
import java.util.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class ApiErrors {
    public record FieldError(String field,String code) {}
    public record Body(Instant timestamp,int status,String code,String message,String path,String requestId,List<FieldError> fieldErrors) {}
    private final Clock clock;
    private final ObjectMapper mapper;
    public ApiErrors(Clock clock,ObjectMapper mapper) { this.clock=clock; this.mapper=mapper; }
    public Body body(int status,String code,String message,List<FieldError> fields,HttpServletRequest request) {
        String id=(String)request.getAttribute(ApiErrors.class.getName());
        if(id==null) { id=UUID.randomUUID().toString(); request.setAttribute(ApiErrors.class.getName(),id); }
        String defaultCode=switch(status) {
            case 400 -> "INVALID_REQUEST"; case 401 -> "AUTHENTICATION_REQUIRED"; case 403 -> "ACCESS_DENIED";
            case 404 -> "RESOURCE_NOT_FOUND"; case 405 -> "METHOD_NOT_ALLOWED"; case 408 -> "REQUEST_EXPIRED";
            case 409 -> "STATE_CONFLICT"; case 415 -> "UNSUPPORTED_MEDIA_TYPE"; case 429 -> "RATE_LIMIT_EXCEEDED";
            default -> status>=500?"INTERNAL_ERROR":"REQUEST_FAILED";
        };
        String defaultMessage=switch(status) {
            case 400 -> "요청 형식 또는 필드를 확인해 주세요."; case 401 -> "인증이 필요합니다.";
            case 403 -> "요청을 수행할 권한이 없습니다."; case 404 -> "요청한 리소스를 찾을 수 없습니다.";
            case 405 -> "지원하지 않는 HTTP 메서드입니다."; case 408 -> "요청이 만료되었습니다.";
            case 409 -> "현재 상태에서 요청을 처리할 수 없습니다."; case 415 -> "지원하지 않는 미디어 형식입니다.";
            case 429 -> "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.";
            default -> status>=500?"요청 처리 중 오류가 발생했습니다.":"요청을 처리할 수 없습니다.";
        };
        return new Body(clock.instant(),status,code==null?defaultCode:code,message==null?defaultMessage:message,
                request.getRequestURI(),id,List.copyOf(fields));
    }
    public void write(int status,HttpServletRequest request,HttpServletResponse response) throws IOException {
        var body=body(status,null,null,List.of(),request);
        response.setStatus(status); response.setContentType("application/json"); response.setCharacterEncoding("UTF-8");
        response.setHeader("X-Request-Id",body.requestId());
        response.getWriter().write(mapper.writeValueAsString(body));
    }
}
