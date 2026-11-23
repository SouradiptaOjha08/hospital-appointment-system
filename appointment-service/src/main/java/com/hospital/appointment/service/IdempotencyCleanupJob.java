package com.hospital.appointment.service;

import com.hospital.appointment.repository.IdempotencyRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Idempotency keys only need to live as long as a client might retry (24 h by default).
 * With several replicas every pod runs this job; that is harmless because a DELETE of old rows
 * is itself idempotent (a scheduler lock such as ShedLock would avoid the duplicate work).
 */
@Component
public class IdempotencyCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyCleanupJob.class);

    private final IdempotencyRecordRepository repository;
    private final Clock clock;
    private final Duration retention;

    public IdempotencyCleanupJob(IdempotencyRecordRepository repository, Clock clock,
                                 @Value("${hospital.idempotency.retention:24h}") Duration retention) {
        this.repository = repository;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(cron = "${hospital.idempotency.cleanup-cron:0 15 * * * *}")
    @Transactional
    public int purgeExpired() {
        int deleted = repository.deleteOlderThan(Instant.now(clock).minus(retention));
        if (deleted > 0) {
            log.info("Deleted {} expired idempotency keys", deleted);
        }
        return deleted;
    }
}
