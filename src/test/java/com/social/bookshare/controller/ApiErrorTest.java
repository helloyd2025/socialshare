package com.social.bookshare.controller;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.*;
import com.social.bookshare.controller.error.*;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

class ApiErrorTest {
    final ApiErrors errors=new ApiErrors(Clock.fixed(Instant.parse("2026-12-19T00:00:00Z"),ZoneOffset.UTC),new tools.jackson.databind.ObjectMapper());
    final org.springframework.test.web.servlet.MockMvc mvc=MockMvcBuilders.standaloneSetup(new FailingController())
            .setControllerAdvice(new ApiExceptionHandler(errors)).build();
    @RestController static class FailingController {
        record Input(@Min(1) int days) {}
        @GetMapping("/api/v1/errors/{kind}") public Object error(@PathVariable String kind) {
            throw switch(kind) {
                case "access" -> new AccessDeniedException("private secret");
                case "auth" -> new BadCredentialsException("private password");
                case "missing" -> new EntityNotFoundException("SELECT private table");
                case "state" -> new IllegalStateException("private SQL");
                case "input" -> new IllegalArgumentException("private token");
                default -> new RuntimeException("SELECT private password=secret");
            };
        }
        @PostMapping("/api/v1/errors") public Object input(@Valid @RequestBody Input input) { return input; }
    }
    @ParameterizedTest @CsvSource({"access,403,ACCESS_DENIED","auth,401,AUTHENTICATION_REQUIRED","missing,404,RESOURCE_NOT_FOUND",
            "state,409,STATE_CONFLICT","input,400,INVALID_REQUEST","server,500,INTERNAL_ERROR"})
    void errorsShareContractAndDoNotExposeInternalMessages(String kind,int status,String code) throws Exception {
        var response=mvc.perform(get("/api/v1/errors/"+kind).queryParam("token","private-secret"))
                .andExpect(status().is(status)).andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.status").value(status)).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.timestamp").value("2026-12-19T00:00:00Z"))
                .andExpect(jsonPath("$.path").value("/api/v1/errors/"+kind)).andExpect(jsonPath("$.fieldErrors").isArray())
                .andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("private","SELECT","password","secret");
        assertThat(response.getHeader("X-Request-Id")).isNotBlank();
        assertThat(response.getContentAsString()).contains(response.getHeader("X-Request-Id"));
    }
    @Test void validationAndMalformedJsonDoNotEchoRejectedValues() throws Exception {
        mvc.perform(post("/api/v1/errors").contentType("application/json").content("{\"days\":0}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("fieldErrors[0].field").value("days"))
                .andExpect(jsonPath("fieldErrors[0].code").value("Min"));
        var response=mvc.perform(post("/api/v1/errors").contentType("application/json").content("{\"days\":\"private-secret\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("INVALID_REQUEST")).andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("private-secret");
        mvc.perform(put("/api/v1/errors")).andExpect(status().isMethodNotAllowed()).andExpect(header().exists("Allow"))
                .andExpect(jsonPath("code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/errors").contentType("text/plain").content("private-secret"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("code").value("UNSUPPORTED_MEDIA_TYPE"));
    }
    @Test void rateLimitFilterKeepsRetryHeaderAndUsesSameJsonAndLeavesStreamsUnbuffered() throws Exception {
        var filter=new RateLimitErrorFilter(errors);
        var request=new org.springframework.mock.web.MockHttpServletRequest("POST","/api/v1/user/reissue");
        var response=new org.springframework.mock.web.MockHttpServletResponse();
        filter.doFilter(request,response,(req,res) -> {
            var http=(jakarta.servlet.http.HttpServletResponse)res;
            http.setStatus(429); http.setHeader("Retry-After","5"); http.getWriter().write("private-secret");
        });
        assertThat(response.getStatus()).isEqualTo(429); assertThat(response.getHeader("Retry-After")).isEqualTo("5");
        assertThat(response.getContentAsString()).contains("RATE_LIMIT_EXCEEDED").doesNotContain("private-secret");
        var stream=new org.springframework.mock.web.MockHttpServletResponse();
        filter.doFilter(new org.springframework.mock.web.MockHttpServletRequest("GET","/api/v1/notifications/subscribe/1"),stream,
                (req,res) -> { assertThat(res).isSameAs(stream); res.getWriter().write("connected"); });
        assertThat(stream.getContentAsString()).isEqualTo("connected");
    }
}
