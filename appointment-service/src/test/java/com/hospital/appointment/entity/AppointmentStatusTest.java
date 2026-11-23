package com.hospital.appointment.entity;

import com.hospital.appointment.exception.InvalidStatusTransitionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.Stream;

import static com.hospital.appointment.entity.AppointmentStatus.BOOKED;
import static com.hospital.appointment.entity.AppointmentStatus.CANCELLED;
import static com.hospital.appointment.entity.AppointmentStatus.COMPLETED;
import static com.hospital.appointment.entity.AppointmentStatus.CONFIRMED;
import static com.hospital.appointment.entity.AppointmentStatus.NO_SHOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Rule 4: every one of the 25 (from, to) pairs is checked against the lifecycle diagram. */
class AppointmentStatusTest {

    private static final Set<String> ALLOWED = Set.of(
            "BOOKED->CONFIRMED", "BOOKED->CANCELLED",
            "CONFIRMED->COMPLETED", "CONFIRMED->CANCELLED", "CONFIRMED->NO_SHOW");

    static Stream<Arguments> allPairs() {
        return Stream.of(AppointmentStatus.values())
                .flatMap(from -> Stream.of(AppointmentStatus.values()).map(to -> Arguments.of(from, to)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("allPairs")
    void onlyDocumentedTransitionsAreAllowed(AppointmentStatus from, AppointmentStatus to) {
        assertThat(from.canTransitionTo(to)).isEqualTo(ALLOWED.contains(from + "->" + to));
    }

    @Test
    void cancellingFreesTheSlotAndFinalStatesStayFinal() {
        Appointment a = Appointment.book(20L, 2L, 1L, 4L, LocalDateTime.of(2026, 12, 2, 10, 0),
                LocalDateTime.of(2026, 12, 2, 10, 30), "x");
        assertThat(a.getActiveSlot()).isTrue();

        a.transitionTo(CONFIRMED);
        assertThat(a.getActiveSlot()).isTrue();
        a.cancel("ill");

        assertThat(a.getStatus()).isEqualTo(CANCELLED);
        assertThat(a.getActiveSlot()).isNull();             // NULL, not FALSE: see the unique index
        assertThat(a.getCancellationReason()).isEqualTo("ill");
        assertThatThrownBy(() -> a.transitionTo(CONFIRMED))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessage("Cannot change an appointment from CANCELLED to CONFIRMED");
    }

    @Test
    void statusHelpers() {
        assertThat(AppointmentStatus.openStatuses()).containsExactlyInAnyOrder(BOOKED, CONFIRMED);
        assertThat(COMPLETED.holdsSlot()).isTrue();
        assertThat(NO_SHOW.isOpen()).isFalse();
    }
}
