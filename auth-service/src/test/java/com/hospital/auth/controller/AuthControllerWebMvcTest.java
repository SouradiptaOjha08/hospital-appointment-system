package com.hospital.auth.controller;

import com.hospital.auth.dto.UserResponse;
import com.hospital.auth.entity.Role;
import com.hospital.auth.security.ProblemDetailAuthHandlers;
import com.hospital.auth.security.SecurityConfig;
import com.hospital.auth.service.TokenService;
import com.hospital.auth.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web slice: controller + security + error handler only, service layer mocked.
 * jwt() fakes an already-validated token, so we test the authorization rules in isolation.
 */
@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, ProblemDetailAuthHandlers.class})
@ActiveProfiles("test")
class AuthControllerWebMvcTest {

    private static final String NEW_DOCTOR = """
            {"username":"dr.new","email":"dr.new@hospital.example","password":"Doctor@123","role":"DOCTOR"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;
    @MockitoBean
    private TokenService tokenService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void patientCannotCreateUsers() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_PATIENT")))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_DOCTOR))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/forbidden"));
    }

    @Test
    void adminCanCreateDoctorLogin() throws Exception {
        when(userService.createUser(any())).thenReturn(
                new UserResponse(9L, "dr.new", "dr.new@hospital.example", Role.DOCTOR, true, Instant.now()));

        mockMvc.perform(post("/api/auth/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_DOCTOR))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/auth/users/9"))
                .andExpect(jsonPath("$.role").value("DOCTOR"));
    }

    @Test
    void meUsesTheTokenSubjectAsUserId() throws Exception {
        when(userService.getById(5L)).thenReturn(
                new UserResponse(5L, "dr.iyer", "sneha.iyer@hospital.example", Role.DOCTOR, true, Instant.now()));

        mockMvc.perform(get("/api/auth/me").with(jwt().jwt(j -> j.subject("5"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("dr.iyer"));
    }

    @Test
    void malformedJsonGivesProblemDetail() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.instance").value("/api/auth/register"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void raceOnUniqueIndexIsReportedAsConflict() throws Exception {
        when(userService.register(any())).thenThrow(new DataIntegrityViolationException("uk_users_username"));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"priya\",\"email\":\"p@example.com\",\"password\":\"Secret123\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/conflict"));
    }

    @Test
    void unexpectedErrorsDoNotLeakDetails() throws Exception {
        when(userService.getById(1L)).thenThrow(new IllegalStateException("db password is hunter2"));

        mockMvc.perform(get("/api/auth/me").with(jwt().jwt(j -> j.subject("1"))))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"));
    }
}
