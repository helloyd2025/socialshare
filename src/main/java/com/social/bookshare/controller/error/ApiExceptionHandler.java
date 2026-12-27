package com.social.bookshare.controller.error;

import java.util.*;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.*;
import org.springframework.dao.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import com.social.bookshare.service.LoanExtensionService;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log=LoggerFactory.getLogger(ApiExceptionHandler.class);
    private final ApiErrors errors;
    public ApiExceptionHandler(ApiErrors errors) { this.errors=errors; }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrors.Body> handle(Exception failure,HttpServletRequest request) {
        int status;
        String code=null, message=null;
        List<ApiErrors.FieldError> fields=new ArrayList<>();
        if(failure instanceof ApiException explicit) { status=explicit.getStatus(); code=explicit.getCode(); message=explicit.getMessage(); }
        else if(failure instanceof MethodArgumentNotValidException validation) {
            status=400;
            validation.getBindingResult().getFieldErrors().stream().sorted(Comparator.comparing(org.springframework.validation.FieldError::getField))
                    .forEach(field -> fields.add(new ApiErrors.FieldError(field.getField(),field.getCode()==null?"Invalid":field.getCode())));
        } else if(failure instanceof HandlerMethodValidationException || failure instanceof ConstraintViolationException
                || failure instanceof HttpMessageNotReadableException) status=400;
        else if(failure instanceof org.springframework.beans.ConversionNotSupportedException) status=500;
        else if(failure instanceof org.springframework.beans.TypeMismatchException) status=400;
        else if(failure instanceof AuthenticationException) status=401;
        else if(failure instanceof AccessDeniedException) status=403;
        else if(failure instanceof EntityNotFoundException) status=404;
        else if(failure instanceof com.social.bookshare.service.LoanPickupExpiredException) { status=409; code="LOAN_PICKUP_DEADLINE_PASSED"; }
        else if(failure instanceof LoanExtensionService.Conflict conflict) { status=409; code=conflict.getCode(); }
        else if(failure instanceof IllegalArgumentException) status=400;
        else if(failure instanceof IllegalStateException || failure instanceof DataIntegrityViolationException
                || failure instanceof ConcurrencyFailureException) status=409;
        else if(failure instanceof ErrorResponse error) status=error.getStatusCode().value();
        else status=500;
        if(status==409 && code==null && request.getRequestURI().contains("/giveaways")) code="GIVEAWAY_STATE_CONFLICT";
        if(message==null && code!=null) message=switch(code) {
            case "LOAN_EXTENSION_DEADLINE_PASSED" -> "반납 예정일 당일부터는 연장 신청할 수 없습니다.";
            case "LOAN_EXTENSION_PENDING" -> "진행 중인 연장 신청이 있습니다.";
            case "LOAN_PICKUP_DEADLINE_PASSED" -> "대여 인수 기한이 만료되었습니다. 새로 신청해 주세요.";
            default -> null;
        };
        var body=errors.body(status,code,message,fields,request);
        if(status>=500) log.error("API failure requestId={} exception={}",body.requestId(),failure.getClass().getName());
        var response=ResponseEntity.status(status).contentType(org.springframework.http.MediaType.APPLICATION_JSON).header("X-Request-Id",body.requestId());
        if(failure instanceof ErrorResponse error) response.headers(error.getHeaders());
        return response.body(body);
    }
}
