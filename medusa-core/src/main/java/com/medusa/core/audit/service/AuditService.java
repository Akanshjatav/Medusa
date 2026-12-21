package com.medusa.core.audit.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.core.audit.entity.AuditEvent;
import com.medusa.core.audit.repository.AuditEventRepository;
import com.medusa.core.common.correlation.CorrelationIdFilter;
import com.medusa.core.instance.InstanceProperties;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

/**
 * Records sensitive actions. Events join the caller's transaction, so an action that is rolled
 * back leaves no event. Callers must never pass passwords, tokens, keys or unchecked user input.
 * Modules reach it through {@link AuditRecorder}.
 */
@Service
public class AuditService implements AuditRecorder {

    private static final int MAX_DETAIL = 500;

    private final AuditEventRepository events;
    private final InstanceProperties instance;

    public AuditService(AuditEventRepository events, InstanceProperties instance) {
        this.events = events;
        this.instance = instance;
    }

    /** Any argument except {@code action} may be null when it does not apply. */
    public void record(String action, UUID actorId, UUID organizationId, String target, String detail) {
        events.save(new AuditEvent(
                instance.id(),
                actorId,
                organizationId,
                action,
                target,
                detail != null && detail.length() > MAX_DETAIL ? detail.substring(0, MAX_DETAIL) : detail,
                MDC.get(CorrelationIdFilter.MDC_KEY)));
    }

    @Override
    public void record(AuthenticatedUser actor, String action, String target, String detail) {
        record(action, actor.id(), actor.organizationId(), target, detail);
    }
}
