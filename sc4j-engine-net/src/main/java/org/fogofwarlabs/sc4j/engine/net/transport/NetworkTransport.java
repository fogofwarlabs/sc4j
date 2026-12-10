package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;

import java.io.UncheckedIOException;

/**
 * Carries the turns of a lockstep session over a network: a {@link TickInputTransport} whose owner polls it between turn steps, and after a
 * departure ({@link LockstepTransport#leave}) until the others acknowledged it. The engine's network transport is
 * {@link DatagramLockstepTransport}.
 */
public interface NetworkTransport extends TickInputTransport {
    /**
     * @return {@code true} if the local participant left and every other participant acknowledged its turns and its departure, {@code false} otherwise
     */
    boolean isDepartureComplete();


    /**
     * Handles the waiting messages and sends again what is due, between turn steps and after leaving.
     *
     * @throws UncheckedIOException if the network fails
     */
    void poll();
}
