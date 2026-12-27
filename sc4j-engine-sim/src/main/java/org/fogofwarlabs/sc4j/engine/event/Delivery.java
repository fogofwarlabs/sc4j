package org.fogofwarlabs.sc4j.engine.event;

/**
 * Says when a presentation listener receives the post-events of a tick ({@link PresentationEventBus#addListener}). In a session without
 * rollback each tick is confirmed when it runs, so both deliveries are the same.
 */
public enum Delivery {
    /**
     * At the first play step after the tick ran, before it is confirmed. A rollback that takes the event back or changes it retracts it
     * ({@link PresentationListener#onRetracted}) and delivers the changed event anew. For sounds and effects.
     */
    PREDICTED,
    /**
     * Once the tick is confirmed, with its confirmed content. For message logs, outcome screens and statistics.
     */
    CONFIRMED
}
