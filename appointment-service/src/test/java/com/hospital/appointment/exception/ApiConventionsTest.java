package com.hospital.appointment.exception;

import com.hospital.appointment.support.AbstractAppointmentIT;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import static com.hospital.appointment.support.TestJwt.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * API conventions that must hold for errors Spring raises itself and for every paged list
 * (PROGRESS issues 25 and 26): our ProblemDetail type instead of "about:blank", and max 100 rows per page.
 */
class ApiConventionsTest extends AbstractAppointmentIT {

    @Test
    void unreadableJsonGetsOurProblemType() throws Exception {
        mockMvc.perform(post("/api/appointments").with(user(PRIYA, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"broken\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/bad-request"))
                .andExpect(jsonPath("$.instance").value("/api/appointments"))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void pageSizeIsCappedAt100AndThePageShapeIsStable() throws Exception {
        mockMvc.perform(get("/api/appointments?size=500").with(user(ADMIN, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page.size").value(100))
                .andExpect(jsonPath("$.page.totalElements").exists());
    }

    @Test
    void slugIsTheReasonPhraseWithHyphens() {
        assertThat(GlobalExceptionHandler.slug(HttpStatus.BAD_REQUEST)).isEqualTo("bad-request");
        assertThat(GlobalExceptionHandler.slug(HttpStatus.METHOD_NOT_ALLOWED)).isEqualTo("method-not-allowed");
        assertThat(GlobalExceptionHandler.slug(HttpStatus.UNSUPPORTED_MEDIA_TYPE)).isEqualTo("unsupported-media-type");
    }
}
