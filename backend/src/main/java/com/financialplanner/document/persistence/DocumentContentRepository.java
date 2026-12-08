package com.financialplanner.document.persistence;

import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface DocumentContentRepository extends Repository<DocumentContent, UUID> {

    <S extends DocumentContent> S save(S content);
}
