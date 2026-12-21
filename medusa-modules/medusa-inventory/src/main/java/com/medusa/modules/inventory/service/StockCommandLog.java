package com.medusa.modules.inventory.service;

import com.medusa.contracts.security.AuthenticatedUser;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Remembers idempotency keys, inside the command's transaction. Claiming a key that another
 * request is using right now waits until that request ends.
 */
@Component
class StockCommandLog {

    private final JdbcClient jdbc;
    private final Clock clock;

    StockCommandLog(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * @return the document of the earlier command when this is a repeat, or empty when the key is
     *     new and the caller must go on
     * @throws ResponseStatusException 409 when the key was used for a different command
     */
    Optional<UUID> claim(AuthenticatedUser caller, String key, String requestHash) {
        int inserted = jdbc.sql("""
                insert into inventory_stock_commands
                    (organization_id, idempotency_key, request_hash, created_at, created_by)
                values (:organization, :key, :hash, :now, :user)
                on conflict on constraint uq_inventory_stock_commands_key do nothing""")
                .param("organization", caller.organizationId())
                .param("key", key)
                .param("hash", requestHash)
                .param("now", Timestamp.from(clock.instant()))
                .param("user", caller.id())
                .update();
        if (inserted == 1) {
            return Optional.empty();
        }
        Earlier earlier = jdbc.sql("""
                select request_hash, document_id from inventory_stock_commands
                where organization_id = :organization and idempotency_key = :key""")
                .param("organization", caller.organizationId())
                .param("key", key)
                .query(Earlier.class).single();
        if (!earlier.requestHash().equals(requestHash)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This was already sent once with different content. Check the stock documents before sending it again.");
        }
        return Optional.of(earlier.documentId());
    }

    void complete(AuthenticatedUser caller, String key, UUID documentId) {
        jdbc.sql("""
                update inventory_stock_commands set document_id = :document
                where organization_id = :organization and idempotency_key = :key""")
                .param("document", documentId)
                .param("organization", caller.organizationId())
                .param("key", key)
                .update();
    }

    record Earlier(String requestHash, UUID documentId) {
    }
}
