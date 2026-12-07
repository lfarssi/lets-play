package com.letsplay.user;

import com.letsplay.config.SecurityConfig;
import com.letsplay.exception.ConflictException;
import com.letsplay.exception.GlobalExceptionHandler;
import com.letsplay.exception.NotFoundException;
import com.letsplay.security.CustomUserDetailsService;
import com.letsplay.security.JwtAuthFilter;
import com.letsplay.security.JwtService;
import com.letsplay.user.dto.CreateUserRequest;
import com.letsplay.user.dto.UpdateUserRequest;
import com.letsplay.user.dto.UserResponse;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Date;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = UserController.class)
@Import({SecurityConfig.class, JwtAuthFilter.class, JwtService.class, GlobalExceptionHandler.class})
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    private String authHeaderFor(User actor) {
        when(userRepository.findById(actor.getId())).thenReturn(Optional.of(actor));
        when(customUserDetailsService.loadUserByUsername(actor.getEmail())).thenReturn(actor);
        String token = jwtService.generateToken(actor.getId(), actor.getEmail(), actor.getRole().name());
        return "Bearer " + token;
    }

    private User adminUser() {
        return User.builder()
                .id("admin-1")
                .name("Admin")
                .email("admin@demo.com")
                .passwordHash("hash")
                .role(User.Role.ROLE_ADMIN)
                .build();
    }

    private User regularUser() {
        return User.builder()
                .id("user-1")
                .name("Jane")
                .email("jane@demo.com")
                .passwordHash("hash")
                .role(User.Role.ROLE_USER)
                .build();
    }

    @Test
    void request_withMalformedJwt_returns401() throws Exception {
        mockMvc.perform(get("/users/me")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid token"));

        verifyNoInteractions(userService);
    }

    @Test
    void request_withExpiredJwt_returns401TokenExpired() throws Exception {
        String expiredToken = Jwts.builder()
                .subject("user-1")
                .claim("email", "jane@demo.com")
                .claim("role", "ROLE_USER")
                .issuedAt(Date.from(Instant.now().minusSeconds(120)))
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes()))
                .compact();

        mockMvc.perform(get("/users/me")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Token expired"));

        verifyNoInteractions(userService);
    }

    @Test
    void create_duplicateKeyException_returns409() throws Exception {
        User admin = adminUser();
        when(userService.create(any(CreateUserRequest.class)))
                .thenThrow(new DuplicateKeyException("duplicate key"));

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bob","email":"bob@demo.com","password":"password123"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void users_methodNotAllowed_returns405() throws Exception {
        User admin = adminUser();

        mockMvc.perform(patch("/users/user-1")
                        .header("Authorization", authHeaderFor(admin)))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void users_malformedJson_returns400() throws Exception {
        User admin = adminUser();

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Malformed request body"));
    }

    @Test
    void users_databaseUnavailable_returns503() throws Exception {
        User admin = adminUser();
        when(userService.list()).thenThrow(new DataAccessResourceFailureException("mongo down"));

        mockMvc.perform(get("/users")
                        .header("Authorization", authHeaderFor(admin)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void me_asAuthenticatedUser_returnsOwnProfile() throws Exception {
        User regular = regularUser();
        when(userService.get("user-1"))
                .thenReturn(new UserResponse("user-1", "Jane", "jane@demo.com", "ROLE_USER"));

        mockMvc.perform(get("/users/me")
                        .header("Authorization", authHeaderFor(regular)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("user-1"))
                .andExpect(jsonPath("$.email").value("jane@demo.com"));
    }

    @Test
    void create_unsupportedMediaType_returns415() throws Exception {
        User admin = adminUser();

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("{\"name\":\"Bob\"}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));

        verifyNoInteractions(userService);
    }

    @Test
    void create_asAdmin_returnsCreatedUser() throws Exception {
        User admin = adminUser();
        when(userService.create(any(CreateUserRequest.class)))
                .thenReturn(new UserResponse("user-2", "Bob", "bob@demo.com", "ROLE_ADMIN"));

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bob","email":"bob@demo.com","password":"password123","role":"ROLE_ADMIN"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("user-2"))
                .andExpect(jsonPath("$.name").value("Bob"))
                .andExpect(jsonPath("$.email").value("bob@demo.com"))
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"));
    }

    @Test
    void create_asNonAdmin_returnsForbidden() throws Exception {
        User regular = regularUser();

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(regular))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bob","email":"bob@demo.com","password":"password123","role":"ROLE_USER"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(userService);
    }

    @Test
    void create_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bob","email":"bob@demo.com","password":"password123"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(userService);
    }

    @Test
    void create_invalidPayload_returnsBadRequest() throws Exception {
        User admin = adminUser();

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"   ","email":"bob@demo.com","password":"password123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bob","email":"not-an-email","password":"password123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bob","email":"bob@demo.com","password":"short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bob","email":"bob@demo.com","password":"password123","role":"ROLE_INVALID"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(userService);
    }

    @Test
    void create_emailConflict_returns409() throws Exception {
        User admin = adminUser();
        when(userService.create(any(CreateUserRequest.class)))
                .thenThrow(new ConflictException("Email already in use"));

        mockMvc.perform(post("/users")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bob","email":"taken@demo.com","password":"password123"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void update_asAdmin_returnsUpdatedUser() throws Exception {
        User admin = adminUser();
        when(userService.update(eq("user-1"), any(UpdateUserRequest.class)))
                .thenReturn(new UserResponse("user-1", "Jane Updated", "jane2@demo.com", "ROLE_ADMIN"));

        mockMvc.perform(put("/users/user-1")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Jane Updated","email":"jane2@demo.com","role":"ROLE_ADMIN"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("user-1"))
                .andExpect(jsonPath("$.name").value("Jane Updated"))
                .andExpect(jsonPath("$.email").value("jane2@demo.com"))
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"));
    }

    @Test
    void update_asNonAdmin_returnsForbidden() throws Exception {
        User regular = regularUser();

        mockMvc.perform(put("/users/user-1")
                        .header("Authorization", authHeaderFor(regular))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Hacker"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(userService);
    }

    @Test
    void update_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(put("/users/user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"NoAuth"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(userService);
    }

    @Test
    void update_invalidPayload_returnsBadRequest() throws Exception {
        User admin = adminUser();

        mockMvc.perform(put("/users/user-1")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(put("/users/user-1")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"password":"short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(put("/users/user-1")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(put("/users/user-1")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role":"ROLE_INVALID"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(userService);
    }

    @Test
    void update_notFound_returns404() throws Exception {
        User admin = adminUser();
        when(userService.update(eq("missing"), any(UpdateUserRequest.class)))
                .thenThrow(new NotFoundException("User not found"));

        mockMvc.perform(put("/users/missing")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Valid"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void update_emailConflict_returns409() throws Exception {
        User admin = adminUser();
        when(userService.update(eq("user-1"), any(UpdateUserRequest.class)))
                .thenThrow(new ConflictException("Email already in use"));

        mockMvc.perform(put("/users/user-1")
                        .header("Authorization", authHeaderFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"taken@demo.com"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }
}
