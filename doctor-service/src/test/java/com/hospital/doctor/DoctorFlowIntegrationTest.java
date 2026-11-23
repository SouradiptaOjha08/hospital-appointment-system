package com.hospital.doctor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.doctor.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.DayOfWeek;
import java.time.LocalDate;

import static com.hospital.doctor.support.TestJwt.user;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Departments, doctors, schedules, leave and slots through the HTTP API, with role rules. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DoctorFlowIntegrationTest {

    private static final long ADMIN = 1;
    private static final long PATIENT = 2;
    private static final long DR_MEHTA_USER = 4;
    private static final long DR_IYER_USER = 5;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TestData testData;

    private long cardiology;

    @BeforeEach
    void setUp() throws Exception {
        testData.reset();
        cardiology = id(asAdmin(post("/api/departments"), "{\"name\":\"Cardiology\",\"description\":\"Heart\"}"));
    }

    // ---------------------------------------------------------------- departments

    @Test
    void departmentLifecycle() throws Exception {
        asAdmin(post("/api/departments"), "{\"name\":\"cardiology\"}")
                .andExpect(status().isConflict());                                   // case-insensitive unique
        long ortho = id(asAdmin(post("/api/departments"), "{\"name\":\"Orthopaedics\"}"));

        mockMvc.perform(get("/api/departments").with(user(PATIENT, "PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Cardiology"));

        asAdmin(put("/api/departments/" + ortho), "{\"name\":\"Orthopaedics & Trauma\"}")
                .andExpect(jsonPath("$.name").value("Orthopaedics & Trauma"));
        asAdmin(put("/api/departments/" + ortho), "{\"name\":\"Cardiology\"}").andExpect(status().isConflict());
        mockMvc.perform(get("/api/departments/" + ortho).with(user(PATIENT, "PATIENT")))
                .andExpect(jsonPath("$.name").value("Orthopaedics & Trauma"));

        createDoctor(cardiology, DR_MEHTA_USER, 30);
        mockMvc.perform(delete("/api/departments/" + cardiology).with(user(ADMIN, "ADMIN")))
                .andExpect(status().isConflict());
        mockMvc.perform(delete("/api/departments/" + ortho).with(user(ADMIN, "ADMIN")))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/departments/" + ortho).with(user(ADMIN, "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyAdminWritesDepartments() throws Exception {
        mockMvc.perform(post("/api/departments").with(user(PATIENT, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/departments")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- doctors

    @Test
    void createSearchAndUpdateDoctors() throws Exception {
        long mehta = createDoctor(cardiology, DR_MEHTA_USER, 30);
        long iyer = createDoctor(cardiology, DR_IYER_USER, 15, "Sneha", "Iyer");

        mockMvc.perform(get("/api/doctors").param("departmentId", String.valueOf(cardiology))
                        .param("name", "IYE").with(user(PATIENT, "PATIENT")))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].departmentName").value("Cardiology"));
        mockMvc.perform(get("/api/doctors").param("specialization", "cardio").param("size", "1")
                        .with(user(PATIENT, "PATIENT")))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        mockMvc.perform(get("/api/doctors/me").with(user(DR_MEHTA_USER, "DOCTOR")))
                .andExpect(jsonPath("$.id").value(mehta));
        mockMvc.perform(get("/api/doctors/me").with(user(99, "DOCTOR"))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/doctors/me").with(user(PATIENT, "PATIENT"))).andExpect(status().isForbidden());

        // Deactivate Iyer: gone from the cached department list, still searchable with active=false
        mockMvc.perform(get("/api/departments/" + cardiology + "/doctors").with(user(PATIENT, "PATIENT")))
                .andExpect(jsonPath("$", hasSize(2)));
        asAdmin(put("/api/doctors/" + iyer), doctorJson(cardiology, null, 15, "Sneha", "Iyer", false))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.userId").value(DR_IYER_USER));                // kept when omitted
        mockMvc.perform(get("/api/departments/" + cardiology + "/doctors").with(user(PATIENT, "PATIENT")))
                .andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/api/doctors").param("active", "false").with(user(ADMIN, "ADMIN")))
                .andExpect(jsonPath("$.content[0].lastName").value("Iyer"));
    }

    @Test
    void doctorValidationRules() throws Exception {
        asAdmin(post("/api/doctors"), doctorJson(cardiology, null, 25, "A", "B", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("slotLengthMinutes must be one of 10, 15, 20, 30, 45, 60"));
        asAdmin(post("/api/doctors"), doctorJson(9999L, null, 30, "A", "B", null)).andExpect(status().isNotFound());
        createDoctor(cardiology, DR_MEHTA_USER, 30);
        asAdmin(post("/api/doctors"), doctorJson(cardiology, DR_MEHTA_USER, 30, "A", "B", null))
                .andExpect(status().isConflict());
        asAdmin(post("/api/doctors"), "{\"departmentId\":1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation failed"));
        mockMvc.perform(get("/api/doctors/424242").with(user(ADMIN, "ADMIN"))).andExpect(status().isNotFound());
        asAdmin(put("/api/doctors/424242"), doctorJson(cardiology, null, 30, "A", "B", null))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- schedule, leave, slots

    @Test
    void workingHoursDriveSlotsAndValidation() throws Exception {
        long mehta = createDoctor(cardiology, DR_MEHTA_USER, 30);
        LocalDate monday = TestData.next(DayOfWeek.MONDAY);

        asAdmin(put("/api/doctors/" + mehta + "/working-hours"), """
                {"entries":[{"dayOfWeek":"TUESDAY","startTime":"09:00","endTime":"12:00"},
                            {"dayOfWeek":"MONDAY","startTime":"14:00","endTime":"15:00"},
                            {"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"10:40"}]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dayOfWeek").value("MONDAY"))                // Monday first, by time
                .andExpect(jsonPath("$[0].startTime").value("09:00:00"))
                .andExpect(jsonPath("$[2].dayOfWeek").value("TUESDAY"));

        mockMvc.perform(get("/api/doctors/" + mehta + "/slots").param("date", monday.toString())
                        .with(user(PATIENT, "PATIENT")))
                .andExpect(jsonPath("$.slots", hasSize(5)))                           // 09:00 09:30 10:00 14:00 14:30
                .andExpect(jsonPath("$.slots[0].start").value(monday + "T09:00:00"))
                .andExpect(jsonPath("$.slots[0].end").value(monday + "T09:30:00"));

        validate(mehta, monday + "T09:30").andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.end").value(monday + "T10:00:00"));
        validate(mehta, monday + "T09:10").andExpect(jsonPath("$.reason").value("NOT_A_SLOT_START"));
        validate(mehta, monday + "T12:00").andExpect(jsonPath("$.reason").value("OUTSIDE_WORKING_HOURS"));

        // Leave on that Monday: the cached slots must be evicted
        asAdmin(post("/api/doctors/" + mehta + "/leaves"), "{\"date\":\"" + monday + "\",\"reason\":\"Conference\"}")
                .andExpect(status().isCreated());
        validate(mehta, monday + "T09:30").andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.reason").value("ON_LEAVE"));

        // Deactivating the doctor must also evict cached slots
        asAdmin(put("/api/doctors/" + mehta), doctorJson(cardiology, null, 30, "Anil", "Mehta", false));
        validate(mehta, TestData.next(DayOfWeek.TUESDAY) + "T09:00").andExpect(jsonPath("$.reason").value("DOCTOR_INACTIVE"));
    }

    @Test
    void invalidWorkingHoursAreRejected() throws Exception {
        long mehta = createDoctor(cardiology, DR_MEHTA_USER, 30);
        asAdmin(put("/api/doctors/" + mehta + "/working-hours"), """
                {"entries":[{"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"13:00"},
                            {"dayOfWeek":"MONDAY","startTime":"12:00","endTime":"15:00"}]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("MONDAY: working hours 09:00-13:00 and 12:00-15:00 overlap"));
        asAdmin(put("/api/doctors/" + mehta + "/working-hours"),
                "{\"entries\":[{\"dayOfWeek\":\"MONDAY\",\"startTime\":\"10:00\",\"endTime\":\"09:00\"}]}")
                .andExpect(status().isBadRequest());
        asAdmin(put("/api/doctors/" + mehta + "/working-hours"), "{\"entries\":[{\"dayOfWeek\":\"MONDAY\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation failed"));
        mockMvc.perform(put("/api/doctors/" + mehta + "/working-hours").with(user(DR_MEHTA_USER, "DOCTOR"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"entries\":[]}"))
                .andExpect(status().isForbidden());                                   // doctors cannot edit hours
        asAdmin(put("/api/doctors/777/working-hours"), "{\"entries\":[]}").andExpect(status().isNotFound());
    }

    @Test
    void doctorsManageOnlyTheirOwnLeave() throws Exception {
        long mehta = createDoctor(cardiology, DR_MEHTA_USER, 30);
        long iyer = createDoctor(cardiology, DR_IYER_USER, 15, "Sneha", "Iyer");
        LocalDate day = TestData.next(DayOfWeek.WEDNESDAY);
        String leave = "{\"date\":\"" + day + "\"}";

        String created = mockMvc.perform(post("/api/doctors/" + mehta + "/leaves").with(user(DR_MEHTA_USER, "DOCTOR"))
                        .contentType(MediaType.APPLICATION_JSON).content(leave))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long leaveId = objectMapper.readTree(created).get("id").asLong();

        mockMvc.perform(post("/api/doctors/" + iyer + "/leaves").with(user(DR_MEHTA_USER, "DOCTOR"))
                        .contentType(MediaType.APPLICATION_JSON).content(leave))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/doctors/" + mehta + "/leaves").with(user(PATIENT, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON).content(leave))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/doctors/" + mehta + "/leaves").with(user(DR_MEHTA_USER, "DOCTOR"))
                        .contentType(MediaType.APPLICATION_JSON).content(leave))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/doctors/" + mehta + "/leaves").with(user(DR_MEHTA_USER, "DOCTOR"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"date\":\"2020-01-01\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Leave date must be today or later"));

        mockMvc.perform(get("/api/doctors/" + mehta + "/leaves").with(user(DR_MEHTA_USER, "DOCTOR")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].date").value(day.toString()));
        mockMvc.perform(delete("/api/doctors/" + mehta + "/leaves/" + leaveId).with(user(DR_MEHTA_USER, "DOCTOR")))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/doctors/" + mehta + "/leaves/" + leaveId).with(user(ADMIN, "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void malformedQueryParametersAreBadRequests() throws Exception {
        long mehta = createDoctor(cardiology, DR_MEHTA_USER, 30);
        mockMvc.perform(get("/api/doctors/" + mehta + "/slots").param("date", "next-monday")
                        .with(user(PATIENT, "PATIENT")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/doctors/" + mehta + "/slots").with(user(PATIENT, "PATIENT")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/doctors").param("sort", "salary").with(user(PATIENT, "PATIENT")))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions validate(long doctorId, String start) throws Exception {
        return mockMvc.perform(get("/api/doctors/" + doctorId + "/slots/validate").param("start", start)
                .with(user(PATIENT, "PATIENT"))).andExpect(status().isOk());
    }

    private long createDoctor(long departmentId, Long userId, int slotLength) throws Exception {
        return createDoctor(departmentId, userId, slotLength, "Anil", "Mehta");
    }

    private long createDoctor(long departmentId, Long userId, int slotLength, String first, String last)
            throws Exception {
        return id(asAdmin(post("/api/doctors"), doctorJson(departmentId, userId, slotLength, first, last, null))
                .andExpect(status().isCreated()));
    }

    private ResultActions asAdmin(MockHttpServletRequestBuilder request, String json) throws Exception {
        return mockMvc.perform(request.with(user(ADMIN, "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long id(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private static String doctorJson(Long departmentId, Long userId, int slotLength, String first, String last,
                                     Boolean active) {
        return """
                {"userId":%s,"departmentId":%d,"firstName":"%s","lastName":"%s","specialization":"Cardiology",
                 "email":"%s@hospital.example","phone":"+911140000001","slotLengthMinutes":%d,"active":%s}
                """.formatted(userId, departmentId, first, last, last.toLowerCase(), slotLength, active);
    }
}
