package com.hospital.appointment.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The real security filter chain: when the token cannot be CHECKED (public keys unreachable) the
 * answer is 503 + Retry-After, not a generic 500; a bad token is still 401 (PROGRESS issue 24).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TokenVerificationUnavailableTest {

    private static final String PROTECTED = "/api/appointments";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void keysUnavailableAnswers503WithRetryAfter() throws Exception {
        given(jwtDecoder.decode("some-token")).willThrow(new JwtException(
                "An error occurred while attempting to decode the Jwt: I/O error on GET request"));

        mockMvc.perform(get(PROTECTED).header(HttpHeaders.AUTHORIZATION, "Bearer some-token"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "10"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/service-unavailable"))
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void badTokenIsStill401() throws Exception {
        given(jwtDecoder.decode("bad-token")).willThrow(new BadJwtException("Signed JWT rejected"));

        mockMvc.perform(get(PROTECTED).header(HttpHeaders.AUTHORIZATION, "Bearer bad-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/unauthorized"));
    }
}
