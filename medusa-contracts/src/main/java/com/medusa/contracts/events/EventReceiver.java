package com.medusa.contracts.events;

/**
 * Receives the events of one type from the outbox, as a Spring bean. Each event is delivered to each
 * receiver until {@link #receive} returns, in a transaction of its own; that transaction also marks
 * the event delivered, so work done in the database happens exactly once. Work outside the database,
 * such as a call to another system, may be repeated after a crash and must be safe to repeat: use
 * {@link ReceivedEvent#id()} to recognize an event already handled. While the receiver's module is
 * switched off, its events are skipped. Since contract 1.7.
 *
 * @param <T> the type the event's JSON payload is read as
 */
public interface EventReceiver<T> {

    /** The module the receiver belongs to. */
    String moduleId();

    /** Unique within the module, such as {@code inspect-receipts}; never change it once in use. */
    String name();

    /** The event type it receives. */
    String type();

    Class<T> payloadType();

    /** Throw to have the event delivered again later. */
    void receive(ReceivedEvent<T> event);
}
