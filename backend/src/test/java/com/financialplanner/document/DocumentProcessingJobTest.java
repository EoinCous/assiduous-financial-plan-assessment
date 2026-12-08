package com.financialplanner.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentProcessingJobTest {

    @Test
    void schedulesBoundedRetriesAndRecoversAnAbandonedLease() {
        Instant now = Instant.now();
        UUID workerId = UUID.randomUUID();
        DocumentProcessingJob job = DocumentProcessingJob.queued(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 2);

        job.claim(workerId, now, Duration.ofSeconds(1));
        assertThat(job.fail(workerId, "TRANSIENT_FAILURE", now, Duration.ofSeconds(5))).isTrue();
        assertThat(job.getStatus()).isEqualTo(DocumentProcessingJobStatus.RETRY_WAIT);
        assertThat(job.getNextAttemptAt()).isEqualTo(now.plusSeconds(5));

        Instant retryTime = now.plusSeconds(5);
        job.claim(workerId, retryTime, Duration.ofSeconds(1));
        assertThat(job.recoverExpiredLease(retryTime.plusSeconds(2), Duration.ofSeconds(10))).isFalse();
        assertThat(job.getStatus()).isEqualTo(DocumentProcessingJobStatus.FAILED);
        assertThat(job.getLastErrorCode()).isEqualTo("WORKER_LEASE_EXPIRED");
        assertThat(job.getLockedBy()).isNull();
    }

    @Test
    void rejectsCompletionByAWorkerThatDoesNotOwnTheLease() {
        DocumentProcessingJob job = DocumentProcessingJob.queued(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1);
        job.claim(UUID.randomUUID(), Instant.now(), Duration.ofSeconds(30));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> job.complete(UUID.randomUUID(), Instant.now()))
                .isInstanceOf(IllegalStateException.class);
    }
}
