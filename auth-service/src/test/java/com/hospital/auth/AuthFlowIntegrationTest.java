package com.hospital.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.auth.entity.Role;
import com.hospital.auth.entity.User;
import com.hospital.auth.repository.UserRepository;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Whole application on H2: real BCrypt, real RS256 tokens, real security filter chain.
 * Covers register -> login -> use token, plus every error path a client can hit.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtDecoder jwtDecoder;
    @Autowired
    private RSAKey rsaKey;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void registerLoginAndCallMe() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json("Priya", "Priya@Example.com", "Patient@123")))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.username").value("priya"))
                .andExpect(jsonPath("$.role").value("PATIENT"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        String token = login("PRIYA", "Patient@123");
        Jwt jwt = jwtDecoder.decode(token);
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("PATIENT");
        assertThat(jwt.getHeaders()).containsEntry("kid", rsaKey.getKeyID());

        mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("priya@example.com"));

        User stored = userRepository.findByUsername("priya").orElseThrow();
        assertThat(stored.getPasswordHash()).startsWith("$2a$10$").isNotEqualTo("Patient@123");
        assertThat(stored.getCreatedBy()).isEqualTo("anonymous");
    }

    @Test
    void duplicateUsernameOrEmailIsConflict() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json("rahul", "rahul@example.com", "Patient@123"))).andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json("rahul", "new@example.com", "Patient@123")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/duplicate-user"));
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json("rahul2", "RAHUL@example.com", "Patient@123")))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidRegistrationListsEveryBadField() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json("a", "not-an-email", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors[?(@.field == 'username')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'email')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'password')]").exists());
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSameAnswer() throws Exception {
        saveUser("priya", Role.PATIENT, "Patient@123");

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"priya\",\"password\":\"Wrong@123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid username or password"));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ghost\",\"password\":\"Wrong@123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid username or password"));
    }

    @Test
    void disabledAccountCannotLogIn() throws Exception {
        User user = saveUser("blocked", Role.PATIENT, "Patient@123");
        user.setEnabled(false);
        userRepository.save(user);

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"blocked\",\"password\":\"Patient@123\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void missingOrInvalidTokenIsRejectedWithProblemJson() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/unauthorized"));
        mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void onlyAdminCanCreateAndReadUsers() throws Exception {
        User admin = saveUser("admin", Role.ADMIN, "Admin@123");
        saveUser("priya", Role.PATIENT, "Patient@123");
        String adminToken = login("admin", "Admin@123");
        String patientToken = login("priya", "Patient@123");
        String doctor = "{\"username\":\"dr.new\",\"email\":\"dr.new@hospital.example\","
                + "\"password\":\"Doctor@123\",\"role\":\"DOCTOR\"}";

        mockMvc.perform(post("/api/auth/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON).content(doctor))
                .andExpect(status().isForbidden());

        String created = mockMvc.perform(post("/api/auth/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(doctor))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("DOCTOR"))
                .andReturn().getResponse().getContentAsString();
        long doctorId = objectMapper.readTree(created).get("id").asLong();

        mockMvc.perform(get("/api/auth/users/" + doctorId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/users/999999").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/not-found"));

        // Auditing: the creator is the admin's user id (the JWT subject)
        assertThat(userRepository.findByUsername("dr.new").orElseThrow().getCreatedBy())
                .isEqualTo(String.valueOf(admin.getId()));
    }

    @Test
    void jwksPublishesOnlyThePublicKey() throws Exception {
        mockMvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys", hasSize(1)))
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].alg").value("RS256"))
                .andExpect(jsonPath("$.keys[0].kid").value(rsaKey.getKeyID()))
                .andExpect(jsonPath("$.keys[0].n").exists())
                .andExpect(jsonPath("$.keys[0].d").doesNotExist()); // private exponent must never leak
    }

    @Test
    void correlationIdIsEchoedOrGenerated() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness").header("X-Correlation-Id", "abc-123"))
                .andExpect(header().string("X-Correlation-Id", "abc-123"));
        // Unsafe characters: our filter replaces the ID (never logged), and Spring Security's
        // StrictHttpFirewall rejects the request itself with 400
        String generated = mockMvc.perform(get("/actuator/health/liveness")
                        .header("X-Correlation-Id", "bad\nvalue"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/request-rejected"))
                .andReturn().getResponse().getHeader("X-Correlation-Id");
        assertThat(generated).hasSize(36).doesNotContain("\n");
        // Too long (over 64 chars) is replaced as well
        String tooLong = "a".repeat(65);
        assertThat(mockMvc.perform(get("/actuator/health/liveness").header("X-Correlation-Id", tooLong))
                .andReturn().getResponse().getHeader("X-Correlation-Id")).isNotEqualTo(tooLong);
    }

    private User saveUser(String username, Role role, String password) {
        return userRepository.save(new User(username, username + "@example.com", passwordEncoder.encode(password), role));
    }

    private String login(String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andReturn().getResponse().getContentAsString();
        JsonNode node = objectMapper.readTree(body);
        return node.get("accessToken").asText();
    }

    private static String json(String username, String email, String password) {
        return "{\"username\":\"" + username + "\",\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }
}
