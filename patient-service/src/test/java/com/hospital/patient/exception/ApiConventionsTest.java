package com.hospital.patient.exception;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static com.hospital.patient.support.TestJwt.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * API conventions that must hold for errors Spring raises itself and for every paged list
 * (PROGRESS issues 25 and 26): our ProblemDetail type instead of "about:blank", and max 100 rows per page.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiConventionsTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unreadableJsonGetsOurProblemType() throws Exception {
        mockMvc.perform(post("/api/patients/me").with(user(2, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"broken\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/bad-request"))
                .andExpect(jsonPath("$.instance").value("/api/patients/me"))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void pageSizeIsCappedAt100AndThePageShapeIsStable() throws Exception {
        mockMvc.perform(get("/api/patients?size=500").with(user(1, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page.size").value(100))
                .andExpect(jsonPath("$.page.totalElements").exists());
    }

    @Test
    void wrongMethodGetsOurProblemType() throws Exception {
        mockMvc.perform(delete("/api/patients/me").with(user(2, "PATIENT")))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/method-not-allowed"));
    }

    @Test
    void slugIsTheReasonPhraseWithHyphens() {
        assertThat(GlobalExceptionHandler.slug(HttpStatus.BAD_REQUEST)).isEqualTo("bad-request");
        assertThat(GlobalExceptionHandler.slug(HttpStatus.METHOD_NOT_ALLOWED)).isEqualTo("method-not-allowed");
        assertThat(GlobalExceptionHandler.slug(HttpStatus.UNSUPPORTED_MEDIA_TYPE)).isEqualTo("unsupported-media-type");
    }
}
