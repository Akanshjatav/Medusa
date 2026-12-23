package com.medusa.modules.quality.repository;

import com.medusa.contracts.security.AuthenticatedUser;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Remembers the Idempotency-Key of each request that decided, in its transaction. A request with a
 * key that another request is using right now waits until that one ends.
 */
@Component
public class DecisionRequests {

    private final JdbcClient jdbc;

    DecisionRequests(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @return true when the key is new and the caller must decide; false when the same request was
     *     already decided
     * @throws ResponseStatusException 409 when the key was used for a different request
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claim(AuthenticatedUser caller, String key, String requestHash, UUID inspectionId, Instant now) {
        int inserted = jdbc.sql("""
                insert into quality_decision_requests
                    (organization_id, idempotency_key, request_hash, inspection_id, created_at, created_by)
                values (:organization, :key, :hash, :inspection, :now, :user)
                on conflict on constraint pk_quality_decision_requests do nothing""")
                .param("organization", caller.organizationId())
                .param("key", key)
                .param("hash", requestHash)
                .param("inspection", inspectionId)
                .param("now", Timestamp.from(now))
                .param("user", caller.id())
                .update();
        if (inserted == 1) {
            return true;
        }
        String earlier = jdbc.sql("""
                select request_hash from quality_decision_requests
                where organization_id = :organization and idempotency_key = :key""")
                .param("organization", caller.organizationId())
                .param("key", key)
                .query(String.class).single();
        if (!earlier.equals(requestHash)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This was already sent once with different content. Check the inspection before sending it again.");
        }
        return false;
    }
}
