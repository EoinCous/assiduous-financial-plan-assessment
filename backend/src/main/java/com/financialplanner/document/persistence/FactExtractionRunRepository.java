package com.financialplanner.document.persistence;

import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface FactExtractionRunRepository extends Repository<FactExtractionRun, UUID> {

    <S extends FactExtractionRun> S save(S run);
}
