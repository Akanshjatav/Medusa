package com.medusa.modules.quality.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Running numbers per organization, such as QI-00001. The counter row stays locked until the
 * caller's transaction ends, so a number is never given twice; a rolled back transaction gives its
 * number back.
 */
@Component
public class QualityNumberSequences {

    @PersistenceContext
    private EntityManager entityManager;

    /** @param kind such as {@code QI}; also the number's prefix */
    @Transactional(propagation = Propagation.MANDATORY)
    public String next(UUID organizationId, String kind) {
        Number value = (Number) entityManager.createNativeQuery("""
                        INSERT INTO quality_number_sequences (organization_id, kind, last_value)
                        VALUES (:organizationId, :kind, 1)
                        ON CONFLICT (organization_id, kind)
                        DO UPDATE SET last_value = quality_number_sequences.last_value + 1
                        RETURNING last_value""")
                .setParameter("organizationId", organizationId)
                .setParameter("kind", kind)
                .getSingleResult();
        return String.format("%s-%05d", kind, value.longValue());
    }
}
