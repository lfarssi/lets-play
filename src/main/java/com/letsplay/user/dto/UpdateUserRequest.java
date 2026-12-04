package com.letsplay.user.dto;

import com.letsplay.user.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateUserRequest(
        @Pattern(regexp = ".*\\S.*", message = "Name must not be blank")
        String name,

        @Email(message = "Invalid email format")
        @Pattern(regexp = ".*\\S.*", message = "Email must not be blank")
        String email,

        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        @Pattern(regexp = ".*\\S.*", message = "Password must not be blank")
        String password,

        User.Role role
) {}
