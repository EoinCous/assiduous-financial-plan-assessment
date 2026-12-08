package com.financialplanner.document;

import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface DocumentProcessingJobRepository extends Repository<DocumentProcessingJob, UUID> {

    <S extends DocumentProcessingJob> S save(S job);
}
