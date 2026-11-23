package com.hospital.appointment;

import com.hospital.appointment.support.AbstractAppointmentIT;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rule 1 under real concurrency: many threads hit POST /api/appointments for the SAME slot at the
 * same instant (a latch releases them together). Each request runs in its own thread and its own
 * DB transaction, exactly like separate HTTP requests on separate pods.
 */
class ConcurrentBookingIntegrationTest extends AbstractAppointmentIT {

    private static final int THREADS = 10;

    @RepeatedTest(3)
    void exactlyOnePatientGetsTheSlotAndEveryoneElseGets409() throws Exception {
        LocalDateTime slot = inTwoDays(10, 0);
        List<Callable<Integer>> attempts = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            long patientUser = 100 + i;                                  // ten different patients
            attempts.add(() -> book(patientUser, "PATIENT", 1, slot).andReturn().getResponse().getStatus());
        }

        List<Integer> statuses = runTogether(attempts);

        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(appointmentRepository.count()).isEqualTo(1);
    }

    @Test
    void concurrentRetriesWithTheSameIdempotencyKeyCreateOneBooking() throws Exception {
        LocalDateTime slot = inTwoDays(11, 0);
        List<Callable<Integer>> retries = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            retries.add(() -> book(PRIYA, "PATIENT", 1, slot, null, "same-key")
                    .andReturn().getResponse().getStatus());
        }

        List<Integer> statuses = runTogether(retries);

        // every retry gets the SAME successful answer (one created it, the rest replay it)
        assertThat(statuses).containsOnly(201);
        assertThat(appointmentRepository.count()).isEqualTo(1);
        assertThat(idempotencyRepository.count()).isEqualTo(1);
    }

    private static List<Integer> runTogether(List<Callable<Integer>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();                                          // start line
                    return task.call();
                }));
            }
            ready.await();
            go.countDown();                                              // all threads go at once
            List<Integer> results = new ArrayList<>();
            for (Future<Integer> f : futures) {
                results.add(f.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
