package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;

/**
 * Carries the turns of a lockstep session over a network: a {@link TickInputTransport} that its owner polls between turn steps, so that it
 * answers the other participants, and that finishes a departure ({@link LockstepTransport#leave}) by answering until the others acknowledged
 * it. The engine's network transport is {@link DatagramLockstepTransport}.
 */
public interface NetworkTransport extends TickInputTransport {
    /**
     * @return {@code true} if the local participant left and every other participant acknowledged its turns and its departure, {@code false} otherwise
     */
    boolean isDepartureComplete();


    /**
     * Handles the waiting messages and sends again what is due, between turn steps and after leaving.
     *
     * @throws java.io.UncheckedIOException if the network fails
     */
    void poll();
}
