package com.medusa.contracts.events;

import java.util.UUID;

/**
 * Records an event in the caller's transaction, to be delivered to every {@link EventReceiver} of
 * its type after that transaction commits. If the transaction rolls back, the event never happened;
 * if delivery fails or the application stops, delivery is tried again later. Since contract 1.7.
 */
public interface EventOutbox {

    /**
     * @param organizationId the organization the event belongs to
     * @param type a stable name such as {@code procurement.goods-receipt.posted}; receivers choose
     *     events by it
     * @param payload a record that Jackson can write as JSON; receivers read it as their own type
     * @throws IllegalStateException when no transaction is active
     */
    void publish(UUID organizationId, String type, Object payload);
}
