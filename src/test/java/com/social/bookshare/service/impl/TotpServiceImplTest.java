package com.social.bookshare.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.social.bookshare.domain.User;
import com.social.bookshare.dto.request.TotpVerificationRequest;
import com.social.bookshare.repository.UserRepository;
import com.social.bookshare.utils.EncryptionUtils;

import dev.samstevens.totp.code.CodeVerifier;
import dev.samstevens.totp.qr.QrDataFactory;
import dev.samstevens.totp.qr.QrGenerator;
import dev.samstevens.totp.secret.SecretGenerator;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;

class TotpServiceImplTest {
    private final UserRepository users = mock(UserRepository.class);
    private final CodeVerifier verifier = mock(CodeVerifier.class);
    private final EncryptionUtils encryption = new EncryptionUtils(
            Base64.getEncoder().encodeToString(new byte[32]), new SecureRandom());
    private final TotpServiceImpl service = new TotpServiceImpl(
            mock(SecretGenerator.class), mock(QrDataFactory.class), mock(QrGenerator.class),
            verifier, users, encryption);
    private User user;

    @BeforeEach
    void prepareUser() throws Exception {
        user = User.builder().id(200L).build();
        user.updateTfaSecret(encryption.encryptWithSystemKey("TEST-TOTP-SECRET"));
        when(users.findById(200L)).thenReturn(Optional.of(user));
    }

    @Test
    void authenticationDecryptsSecretUsingInjectedEncryption() {
        user.updateIsTfaEnabled(true);
        when(verifier.isValidCode("TEST-TOTP-SECRET", "123456")).thenReturn(true);
        assertSame(user, service.authenticateTfa(200L, "123456"));
    }

    @Test
    void invalidCodeCannotEnableTwoFactorAuthentication() {
        assertThrows(BadCredentialsException.class,
                () -> service.verifyTfa(200L, new TotpVerificationRequest("000000")));
        assertFalse(user.isTfaEnabled());
    }

    @Test
    void validCodeEnablesTwoFactorAuthentication() {
        when(verifier.isValidCode("TEST-TOTP-SECRET", "123456")).thenReturn(true);
        service.verifyTfa(200L, new TotpVerificationRequest("123456"));
        assertTrue(user.isTfaEnabled());
    }

    @Test
    void disablingClearsSecretAndEnabledFlag() {
        user.updateIsTfaEnabled(true);
        service.disableTfa(200L);
        assertFalse(user.isTfaEnabled());
        assertNull(user.getTfaSecret());
    }

    @Test
    void disablingUnknownUserFailsExplicitly() {
        assertThrows(EntityNotFoundException.class, () -> service.disableTfa(999L));
    }

    @Test
    void disablingInactiveTwoFactorAuthenticationIsRejected() {
        String secret = user.getTfaSecret();
        assertThrows(IllegalStateException.class, () -> service.disableTfa(200L));
        assertEquals(secret, user.getTfaSecret());
    }
}
