package com.letsplay.user;

import com.letsplay.exception.ConflictException;
import com.letsplay.exception.NotFoundException;
import com.letsplay.user.dto.CreateUserRequest;
import com.letsplay.user.dto.UpdateUserRequest;
import com.letsplay.user.dto.UserResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository repo;

    @Mock
    private PasswordEncoder encoder;

    private UserService service;

    @BeforeEach
    void setUp() {
        service = new UserService(repo, encoder);
    }

    @Test
    void create_createsUserWithSpecifiedRoleAndNormalizedFields() {
        when(repo.existsByEmail("new@demo.com")).thenReturn(false);
        when(encoder.encode("password123")).thenReturn("encoded-hash");
        when(repo.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            saved.setId("u-new");
            return saved;
        });

        CreateUserRequest req = new CreateUserRequest(
                "  New Admin  ",
                "  NEW@DEMO.COM  ",
                "password123",
                User.Role.ROLE_ADMIN
        );

        UserResponse res = service.create(req);

        assertEquals("u-new", res.id());
        assertEquals("New Admin", res.name());
        assertEquals("new@demo.com", res.email());
        assertEquals("ROLE_ADMIN", res.role());
        verify(encoder).encode("password123");
        verify(repo).save(argThat(u ->
                "New Admin".equals(u.getName())
                        && "new@demo.com".equals(u.getEmail())
                        && "encoded-hash".equals(u.getPasswordHash())
                        && User.Role.ROLE_ADMIN == u.getRole()
        ));
    }

    @Test
    void create_defaultsRoleToUserWhenRoleIsNull() {
        when(repo.existsByEmail("jane@demo.com")).thenReturn(false);
        when(encoder.encode("password123")).thenReturn("encoded-hash");
        when(repo.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            saved.setId("u-2");
            return saved;
        });

        CreateUserRequest req = new CreateUserRequest("Jane", "jane@demo.com", "password123", null);

        UserResponse res = service.create(req);

        assertEquals("u-2", res.id());
        assertEquals("ROLE_USER", res.role());
    }

    @Test
    void create_throwsConflictWhenEmailAlreadyExists() {
        when(repo.existsByEmail("taken@demo.com")).thenReturn(true);

        CreateUserRequest req = new CreateUserRequest("Jane", "  TAKEN@demo.com ", "password123", User.Role.ROLE_USER);

        assertThrows(ConflictException.class, () -> service.create(req));
        verify(repo, never()).save(any());
        verifyNoInteractions(encoder);
    }

    @Test
    void update_updatesAllProvidedFields() {
        User existing = User.builder()
                .id("u1")
                .name("Old Name")
                .email("old@demo.com")
                .passwordHash("old-hash")
                .role(User.Role.ROLE_USER)
                .build();

        when(repo.findById("u1")).thenReturn(Optional.of(existing));
        when(repo.findByEmail("new@demo.com")).thenReturn(Optional.empty());
        when(encoder.encode("newPassword123")).thenReturn("new-hash");
        when(repo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateUserRequest req = new UpdateUserRequest(
                "  New Name  ",
                "  NEW@DEMO.COM  ",
                "newPassword123",
                User.Role.ROLE_ADMIN
        );

        UserResponse res = service.update("u1", req);

        assertEquals("u1", res.id());
        assertEquals("New Name", res.name());
        assertEquals("new@demo.com", res.email());
        assertEquals("ROLE_ADMIN", res.role());
        assertEquals("new-hash", existing.getPasswordHash());
    }

    @Test
    void update_partialUpdatePreservesUnchangedFields() {
        User existing = User.builder()
                .id("u1")
                .name("Jane")
                .email("jane@demo.com")
                .passwordHash("keep-hash")
                .role(User.Role.ROLE_USER)
                .build();

        when(repo.findById("u1")).thenReturn(Optional.of(existing));
        when(repo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateUserRequest req = new UpdateUserRequest(null, null, null, User.Role.ROLE_ADMIN);

        UserResponse res = service.update("u1", req);

        assertEquals("Jane", res.name());
        assertEquals("jane@demo.com", res.email());
        assertEquals("ROLE_ADMIN", res.role());
        assertEquals("keep-hash", existing.getPasswordHash());
        verifyNoInteractions(encoder);
    }

    @Test
    void update_allowsKeepingOwnEmail() {
        User existing = User.builder()
                .id("u1")
                .name("Jane")
                .email("jane@demo.com")
                .passwordHash("hash")
                .role(User.Role.ROLE_USER)
                .build();

        when(repo.findById("u1")).thenReturn(Optional.of(existing));
        when(repo.findByEmail("jane@demo.com")).thenReturn(Optional.of(existing));
        when(repo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateUserRequest req = new UpdateUserRequest("Jane Updated", "JANE@demo.com", null, null);

        UserResponse res = service.update("u1", req);

        assertEquals("Jane Updated", res.name());
        assertEquals("jane@demo.com", res.email());
    }

    @Test
    void update_throwsConflictWhenEmailBelongsToAnotherUser() {
        User existing = User.builder()
                .id("u1")
                .name("Jane")
                .email("jane@demo.com")
                .passwordHash("hash")
                .role(User.Role.ROLE_USER)
                .build();

        User other = User.builder()
                .id("u2")
                .name("Other")
                .email("taken@demo.com")
                .passwordHash("hash2")
                .role(User.Role.ROLE_USER)
                .build();

        when(repo.findById("u1")).thenReturn(Optional.of(existing));
        when(repo.findByEmail("taken@demo.com")).thenReturn(Optional.of(other));

        UpdateUserRequest req = new UpdateUserRequest(null, "taken@demo.com", null, null);

        assertThrows(ConflictException.class, () -> service.update("u1", req));
        verify(repo, never()).save(any());
    }

    @Test
    void update_throwsNotFoundWhenUserMissing() {
        when(repo.findById("missing")).thenReturn(Optional.empty());

        UpdateUserRequest req = new UpdateUserRequest("Name", null, null, null);

        assertThrows(NotFoundException.class, () -> service.update("missing", req));
    }
}
