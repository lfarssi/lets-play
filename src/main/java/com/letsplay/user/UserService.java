package com.letsplay.user;

import com.letsplay.exception.ConflictException;
import com.letsplay.exception.NotFoundException;
import com.letsplay.user.dto.CreateUserRequest;
import com.letsplay.user.dto.UpdateUserRequest;
import com.letsplay.user.dto.UserResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class UserService {
    private final UserRepository repo;
    private final PasswordEncoder encoder;

    @Autowired
    public UserService(UserRepository repo, PasswordEncoder encoder) {
        this.repo = repo;
        this.encoder = encoder;
    }

    public UserResponse create(CreateUserRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase();
        if (repo.existsByEmail(normalizedEmail)) {
            throw new ConflictException("Email already in use");
        }

        User user = User.builder()
                .name(req.name().trim())
                .email(normalizedEmail)
                .passwordHash(encoder.encode(req.password()))
                .role(req.role() != null ? req.role() : User.Role.ROLE_USER)
                .build();

        return toResponse(repo.save(user));
    }

    public List<UserResponse> list() {
        return repo.findAll().stream().map(this::toResponse).toList();
    }

    public UserResponse get(String id) {
        User u = repo.findById(id).orElseThrow(() -> new NotFoundException("User not found"));
        return toResponse(u);
    }

    public UserResponse update(String id, UpdateUserRequest req) {
        User u = repo.findById(id).orElseThrow(() -> new NotFoundException("User not found"));

        if (req.name() != null) {
            u.setName(req.name().trim());
        }

        if (req.email() != null) {
            String normalizedEmail = req.email().trim().toLowerCase();
            repo.findByEmail(normalizedEmail)
                    .filter(existing -> !existing.getId().equals(u.getId()))
                    .ifPresent(existing -> {
                        throw new ConflictException("Email already in use");
                    });
            u.setEmail(normalizedEmail);
        }

        if (req.password() != null) {
            u.setPasswordHash(encoder.encode(req.password()));
        }

        if (req.role() != null) {
            u.setRole(req.role());
        }

        return toResponse(repo.save(u));
    }

    public void delete(String id) {
        User u = repo.findById(id).orElseThrow(() -> new NotFoundException("User not found"));
        repo.delete(u);
    }

    private UserResponse toResponse(User u) {
        return new UserResponse(u.getId(), u.getName(), u.getEmail(), u.getRole().name());
    }
}
