package com.medusa.contracts.audit;

import com.medusa.contracts.security.AuthenticatedUser;

/**
 * Lets a module record a sensitive action in the platform's audit log, with the instance, the
 * actor, the actor's organization and the request's correlation ID filled in by the platform.
 * The event joins the caller's transaction, so an action that is rolled back leaves no event.
 */
public interface AuditRecorder {

    /**
     * @param action what happened, starting with the module's own key prefix, such as
     *               {@code warehouse.created}
     * @param target what it happened to, such as {@code warehouse:<id>}; null when nothing
     * @param detail a short, safe description; never passwords, tokens, keys or raw user input
     *               that has not been validated. Null when there is none.
     */
    void record(AuthenticatedUser actor, String action, String target, String detail);
}
