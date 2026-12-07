package com.letsplay.auth;

import com.letsplay.auth.dto.RegisterRequest;
import com.letsplay.exception.ConflictException;
import com.letsplay.security.JwtService;
import com.letsplay.user.User;
import com.letsplay.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepo;

    @Mock
    private PasswordEncoder encoder;

    @Mock
    private AuthenticationManager authManager;

    @Mock
    private JwtService jwtService;

    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(userRepo, encoder, authManager, jwtService);
    }

    @Test
    void register_normalizesEmailAndTrimsName() {
        when(userRepo.existsByEmail("jane@demo.com")).thenReturn(false);
        when(encoder.encode("password123")).thenReturn("hash");

        service.register(new RegisterRequest("  Jane  ", "  JANE@DEMO.COM ", "password123"));

        verify(userRepo).save(argThat(u ->
                "Jane".equals(u.getName())
                        && "jane@demo.com".equals(u.getEmail())
                        && "hash".equals(u.getPasswordHash())
                        && User.Role.ROLE_USER == u.getRole()
        ));
    }

    @Test
    void register_throwsConflictForCaseVariantExistingEmail() {
        when(userRepo.existsByEmail("jane@demo.com")).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> service.register(new RegisterRequest("Jane", "Jane@Demo.com", "password123")));

        verify(userRepo, never()).save(any());
        verifyNoInteractions(encoder);
    }
}
