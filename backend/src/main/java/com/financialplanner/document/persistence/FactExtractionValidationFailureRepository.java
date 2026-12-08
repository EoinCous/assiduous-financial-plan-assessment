package com.financialplanner.document.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface FactExtractionValidationFailureRepository
        extends Repository<FactExtractionValidationFailure, UUID> {

    <S extends FactExtractionValidationFailure> List<S> saveAll(Iterable<S> failures);
}
