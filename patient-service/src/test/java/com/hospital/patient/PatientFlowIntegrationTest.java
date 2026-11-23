package com.hospital.patient;

import com.hospital.patient.repository.PatientRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static com.hospital.patient.support.TestJwt.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PatientFlowIntegrationTest {

    private static final long PRIYA = 2;
    private static final long RAHUL = 3;
    private static final long ADMIN = 1;
    private static final long DOCTOR = 4;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PatientRepository patientRepository;

    @BeforeEach
    void clean() {
        patientRepository.deleteAll();
    }

    @Test
    void patientCreatesReadsAndUpdatesOwnProfile() throws Exception {
        createProfile(PRIYA, "Priya", "Sharma", "priya@example.com")
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.userId").value(PRIYA))
                .andExpect(jsonPath("$.bloodGroup").value("B+"));

        mockMvc.perform(get("/api/patients/me").with(user(PRIYA, "PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Priya"));

        mockMvc.perform(put("/api/patients/me").with(user(PRIYA, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Priya", "Sharma-Rao", "Priya.New@Example.com", "AB_NEGATIVE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName").value("Sharma-Rao"))
                .andExpect(jsonPath("$.email").value("priya.new@example.com"))
                .andExpect(jsonPath("$.bloodGroup").value("AB-"));

        var saved = patientRepository.findByUserId(PRIYA).orElseThrow();
        assertThat(saved.getVersion()).isEqualTo(1L);          // @Version bumped by the update
        assertThat(saved.getCreatedBy()).isEqualTo("2");      // auditing: JWT subject
    }

    @Test
    void secondProfileForSameAccountIsConflict() throws Exception {
        createProfile(PRIYA, "Priya", "Sharma", "priya@example.com").andExpect(status().isCreated());
        createProfile(PRIYA, "Priya", "Again", "p2@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://hospital.local/problems/conflict"));
    }

    @Test
    void patientCanReadOwnProfileByIdButNotSomeoneElses() throws Exception {
        long priyaId = idOf(createProfile(PRIYA, "Priya", "Sharma", "priya@example.com"));
        long rahulId = idOf(createProfile(RAHUL, "Rahul", "Verma", "rahul@example.com"));

        mockMvc.perform(get("/api/patients/" + priyaId).with(user(PRIYA, "PATIENT"))).andExpect(status().isOk());
        mockMvc.perform(get("/api/patients/" + rahulId).with(user(PRIYA, "PATIENT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/patients/" + rahulId).with(user(ADMIN, "ADMIN"))).andExpect(status().isOk());
        mockMvc.perform(get("/api/patients/999999").with(user(ADMIN, "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminSearchIsPagedSortedAndFiltered() throws Exception {
        createProfile(PRIYA, "Priya", "Sharma", "priya@example.com");
        createProfile(RAHUL, "Rahul", "Verma", "rahul@example.com");
        createProfile(10, "Neha", "Sharma", "neha@example.com");

        mockMvc.perform(get("/api/patients").param("name", "SHAR").param("sort", "firstName,desc")
                        .with(user(ADMIN, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].firstName").value("Priya"))
                .andExpect(jsonPath("$.content[1].firstName").value("Neha"));

        mockMvc.perform(get("/api/patients").param("email", "RAHUL@example.com").with(user(ADMIN, "ADMIN")))
                .andExpect(jsonPath("$.page.totalElements").value(1));

        mockMvc.perform(get("/api/patients").param("size", "1").with(user(ADMIN, "ADMIN")))
                .andExpect(jsonPath("$.page.totalPages").value(3))
                .andExpect(jsonPath("$.page.size").value(1));

        mockMvc.perform(get("/api/patients").param("sort", "password").with(user(ADMIN, "ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown sort property 'password'"));
    }

    @Test
    void roleRules() throws Exception {
        mockMvc.perform(get("/api/patients").with(user(PRIYA, "PATIENT"))).andExpect(status().isForbidden());
        createProfile(DOCTOR, "Doc", "Tor", "doc@example.com", "DOCTOR").andExpect(status().isForbidden());
        mockMvc.perform(get("/api/patients/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void readingProfileBeforeCreatingItIsNotFound() throws Exception {
        mockMvc.perform(get("/api/patients/me").with(user(RAHUL, "PATIENT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No patient profile for this account yet"));
    }

    @Test
    void invalidProfileListsEveryBadField() throws Exception {
        String invalid = """
                {"firstName":"","lastName":"Sharma","dateOfBirth":"2999-01-01","gender":"FEMALE",
                 "phone":"12ab","email":"nope","emergencyContactPhone":"1"}
                """;
        mockMvc.perform(post("/api/patients/me").with(user(PRIYA, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(5));
    }

    @Test
    void unknownEnumValueIsBadRequest() throws Exception {
        mockMvc.perform(post("/api/patients/me").with(user(PRIYA, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Priya", "Sharma", "p@example.com", "Z+")))
                .andExpect(status().isBadRequest());
    }

    private ResultActions createProfile(long userId, String first, String last, String email) throws Exception {
        return createProfile(userId, first, last, email, "PATIENT");
    }

    private ResultActions createProfile(long userId, String first, String last, String email, String role)
            throws Exception {
        return mockMvc.perform(post("/api/patients/me").with(user(userId, role))
                .contentType(MediaType.APPLICATION_JSON).content(body(first, last, email, "B+")));
    }

    private static long idOf(ResultActions result) throws Exception {
        String json = result.andReturn().getResponse().getContentAsString();
        return Long.parseLong(json.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private static String body(String first, String last, String email, String bloodGroup) {
        return """
                {"firstName":"%s","lastName":"%s","dateOfBirth":"1992-04-15","gender":"FEMALE",
                 "phone":"+919876543210","email":"%s","bloodGroup":"%s",
                 "emergencyContactName":"Amit","emergencyContactPhone":"+919876543211"}
                """.formatted(first, last, email, bloodGroup);
    }
}
