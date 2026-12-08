package com.financialplanner.document.persistence;

import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface DocumentParseRunRepository extends Repository<DocumentParseRun, UUID> {

    <S extends DocumentParseRun> S save(S run);
}
