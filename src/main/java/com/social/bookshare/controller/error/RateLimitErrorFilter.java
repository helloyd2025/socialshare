package com.social.bookshare.controller.error;

import java.io.IOException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RateLimitErrorFilter extends OncePerRequestFilter {
    private final ApiErrors errors;
    public RateLimitErrorFilter(ApiErrors errors) { this.errors=errors; }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) { return !request.getRequestURI().equals("/api/v1/user/reissue"); }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        var cached=new ContentCachingResponseWrapper(response);
        cached.setCharacterEncoding("UTF-8");
        chain.doFilter(request,cached);
        if(cached.getStatus()==429) { cached.resetBuffer(); errors.write(429,request,cached); }
        cached.copyBodyToResponse();
    }
}
