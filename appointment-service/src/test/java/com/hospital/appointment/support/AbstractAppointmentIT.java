package com.hospital.appointment.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.appointment.client.DaySlots;
import com.hospital.appointment.client.DoctorClient;
import com.hospital.appointment.client.DoctorSummary;
import com.hospital.appointment.client.DownstreamNotFoundException;
import com.hospital.appointment.client.PatientClient;
import com.hospital.appointment.client.PatientSummary;
import com.hospital.appointment.client.SlotValidation;
import com.hospital.appointment.repository.AppointmentRepository;
import com.hospital.appointment.repository.IdempotencyRecordRepository;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static com.hospital.appointment.support.TestJwt.user;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Whole appointment-service on H2. Only the two Feign INTERFACES are mocked; PatientDirectory and
 * DoctorDirectory (with their Retry / CircuitBreaker aspects) are real.
 * <p>
 * Fake world:
 * <ul>
 *   <li>a PATIENT with user id U has patient id U*10 (user 3 has no profile yet);</li>
 *   <li>doctor D (any id except 99) has login user id D+3, 30-minute slots on :00 and :30,
 *       09:00-12:00 every day.</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractAppointmentIT {

    public static final ZoneId HOSPITAL = ZoneId.of("Asia/Kolkata");
    public static final long ADMIN = 1;
    public static final long PRIYA = 2;          // patient 20
    public static final long NO_PROFILE = 3;     // patient without profile
    public static final long DR_MEHTA_USER = 4;  // doctor 1
    public static final long DR_IYER_USER = 5;   // doctor 2
    public static final long RAHUL = 6;          // patient 60
    public static final long UNKNOWN_DOCTOR = 99;

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected ObjectMapper objectMapper;
    @Autowired
    protected AppointmentRepository appointmentRepository;
    @Autowired
    protected IdempotencyRecordRepository idempotencyRepository;
    @Autowired
    protected CircuitBreakerRegistry circuitBreakers;

    @MockitoBean
    protected PatientClient patientClient;
    @MockitoBean
    protected DoctorClient doctorClient;

    @BeforeEach
    void resetWorld() {
        appointmentRepository.deleteAllInBatch();
        idempotencyRepository.deleteAllInBatch();
        circuitBreakers.getAllCircuitBreakers().forEach(cb -> cb.reset());
        reset(patientClient, doctorClient);

        lenient().when(patientClient.me()).thenAnswer(inv -> {
            long userId = Long.parseLong(SecurityContextHolder.getContext().getAuthentication().getName());
            if (userId == NO_PROFILE) {
                throw new DownstreamNotFoundException("no profile");
            }
            return new PatientSummary(userId * 10, userId, "Pat", "Ient");
        });
        lenient().when(patientClient.byId(anyLong())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            if (id % 10 != 0) {
                throw new DownstreamNotFoundException("no patient");
            }
            return new PatientSummary(id, id / 10, "Pat", "Ient");
        });
        lenient().when(doctorClient.byId(anyLong())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            if (id == UNKNOWN_DOCTOR) {
                throw new DownstreamNotFoundException("no doctor");
            }
            return new DoctorSummary(id, id + 3, 1L, "Doc", "Tor", 30, true);
        });
        lenient().when(doctorClient.validateSlot(anyLong(), any())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            LocalDateTime start = inv.getArgument(1);
            boolean onBoundary = start.getMinute() % 30 == 0 && start.getSecond() == 0;
            return onBoundary
                    ? new SlotValidation(id, start, start.plusMinutes(30), true, null)
                    : new SlotValidation(id, start, null, false, "NOT_A_SLOT_START");
        });
        lenient().when(doctorClient.slots(anyLong(), any())).thenAnswer(inv -> {
            LocalDate date = inv.getArgument(1);
            List<DaySlots.Slot> slots = new ArrayList<>();
            for (LocalDateTime t = date.atTime(9, 0); t.isBefore(date.atTime(12, 0)); t = t.plusMinutes(30)) {
                slots.add(new DaySlots.Slot(t, t.plusMinutes(30)));
            }
            return new DaySlots(inv.getArgument(0), date, 30, true, false, slots);
        });
    }

    /** A slot two days from now at the given time: always in the future and outside the 2-hour window. */
    protected static LocalDateTime inTwoDays(int hour, int minute) {
        return LocalDate.now(HOSPITAL).plusDays(2).atTime(hour, minute);
    }

    /** The next :00 or :30 that is between 60 and 90 minutes away: inside the 2-hour cancellation window. */
    protected static LocalDateTime withinTwoHours() {
        LocalDateTime t = LocalDateTime.now(HOSPITAL).plusMinutes(60).truncatedTo(ChronoUnit.MINUTES);
        int add = (30 - t.getMinute() % 30) % 30;
        return t.plusMinutes(add);
    }

    protected ResultActions book(long userId, String role, long doctorId, LocalDateTime start) throws Exception {
        return book(userId, role, doctorId, start, null, null);
    }

    protected ResultActions book(long userId, String role, long doctorId, LocalDateTime start, Long patientId,
                                 String idempotencyKey) throws Exception {
        var request = post("/api/appointments").with(user(userId, role))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bookingJson(doctorId, start, patientId, "Check-up"));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
    }

    protected static String bookingJson(long doctorId, LocalDateTime start, Long patientId, String reason) {
        return "{\"doctorId\":" + doctorId + ",\"slotStart\":\"" + start + "\""
                + (patientId == null ? "" : ",\"patientId\":" + patientId)
                + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}";
    }

    protected long id(ResultActions result) throws Exception {
        return json(result).get("id").asLong();
    }

    protected JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
