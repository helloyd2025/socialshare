package com.social.bookshare.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.social.bookshare.controller.api.LoginController;
import com.social.bookshare.controller.error.*;
import com.social.bookshare.config.security.JwtTokenProvider;
import com.social.bookshare.domain.User;
import com.social.bookshare.dto.response.TokenResponse;
import com.social.bookshare.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class LoginContractTest {
    @Test void loginSuccessKeepsCookieAndPublicResponseWhileFailuresUseCommonError() throws Exception {
        var users=mock(UserService.class); var auth=mock(AuthService.class);
        var controller=new LoginController(users,auth,mock(JwtTokenProvider.class));
        org.springframework.test.util.ReflectionTestUtils.setField(controller,"refreshTokenValidTime",604800000L);
        var user=User.builder().id(1L).name("fixture").email("fixture@example.test").role(User.Role.USER).build();
        when(users.authenticatePlainLevel(any(),eq(User.Role.USER))).thenReturn(user);
        when(auth.issueTokens(user)).thenReturn(TokenResponse.success("fixture-access","fixture-refresh"));
        var mvc=MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new ApiExceptionHandler(new ApiErrors(java.time.Clock.systemUTC(),new tools.jackson.databind.ObjectMapper()))).build();
        mvc.perform(post("/api/v1/user/login").contentType("application/json").content("{\"email\":\"fixture@example.test\",\"password\":\"fixture\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("accessToken").value("fixture-access"))
                .andExpect(jsonPath("refreshToken").doesNotExist()).andExpect(cookie().httpOnly("refreshToken",true))
                .andExpect(cookie().secure("refreshToken",true));
        when(users.authenticatePlainLevel(any(),eq(User.Role.USER))).thenThrow(new org.springframework.security.authentication.BadCredentialsException("private password"));
        mvc.perform(post("/api/v1/user/login").contentType("application/json").content("{\"email\":\"fixture@example.test\",\"password\":\"fixture\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("code").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(post("/api/v1/user/reissue")).andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("INVALID_REQUEST"));
    }
}
