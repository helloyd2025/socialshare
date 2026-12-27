package com.social.bookshare.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.social.bookshare.domain.User;
import com.social.bookshare.domain.UserKey;
import com.social.bookshare.dto.request.UserKeyRegisterRequest;
import com.social.bookshare.repository.UserKeyRepository;
import com.social.bookshare.repository.UserRepository;
import com.social.bookshare.utils.EncryptionUtils;

import jakarta.persistence.EntityNotFoundException;

class UserKeyServiceImplTest {
    private final UserKeyRepository keys = mock(UserKeyRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final EncryptionUtils encryption = new EncryptionUtils(
            Base64.getEncoder().encodeToString(new byte[32]), new SecureRandom());
    private final UserKeyServiceImpl service = new UserKeyServiceImpl(keys, users, passwords, encryption);

    private UserKeyRegisterRequest request() {
        UserKeyRegisterRequest request = mock(UserKeyRegisterRequest.class);
        when(request.getPassword()).thenReturn("test-password");
        when(request.getApiKey()).thenReturn("test-api-key");
        when(request.getType()).thenReturn("GEMINI");
        return request;
    }

    @Test
    void registrationStoresEncryptedKeyThatCanBeDecrypted() throws Exception {
        byte[] salt = new byte[16];
        User user = User.builder().id(200L).password("encoded-password").encryptionSalt(salt).build();
        when(users.findById(200L)).thenReturn(Optional.of(user));
        when(passwords.matches("test-password", "encoded-password")).thenReturn(true);
        when(keys.save(any(UserKey.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserKey saved = service.registerKey(200L, request());

        assertNotEquals("test-api-key", saved.getKey());
        assertEquals("test-api-key", encryption.decryptHybrid("test-password", salt, saved.getKey()));
        assertEquals("GEMINI", saved.getType());
        verify(keys).save(saved);
    }

    @Test
    void incorrectPasswordDoesNotStoreKey() {
        when(users.findById(200L)).thenReturn(Optional.of(
                User.builder().password("encoded-password").build()));
        assertThrows(BadCredentialsException.class, () -> service.registerKey(200L, request()));
        verifyNoInteractions(keys);
    }

    @Test
    void unknownUserDoesNotStoreKey() {
        assertThrows(EntityNotFoundException.class, () -> service.registerKey(999L, request()));
        verifyNoInteractions(keys, passwords);
    }
}
