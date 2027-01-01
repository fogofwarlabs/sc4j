package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Filters the window input of a client with a control. Events pass while the client time follows the host time
 * ({@link SimulationControl#isTimeHeld()}) and are dropped otherwise. The release of a key or button passes only if its press passed, and the
 * cancellation of a composition always passes.
 */
final class WindowInputFilter {
    private final @NotNull SimulationControl simulation;

    private final @NotNull Set<@NotNull Key> heldKeys;
    private final @NotNull Set<@NotNull PointerButton> heldButtons;

    /**
     * Creates a {@link WindowInputFilter} instance without held keys and buttons.
     *
     * @param simulation the simulation control of the client
     */
    WindowInputFilter(@NotNull SimulationControl simulation) {
        this.simulation = simulation;

        this.heldKeys    = EnumSet.noneOf(Key.class);
        this.heldButtons = EnumSet.noneOf(PointerButton.class);
    }

    /**
     * @return {@code true} if the client time follows the host time and events pass, {@code false} otherwise
     */
    boolean isOpen() {
        return !this.simulation.isTimeHeld();
    }


    /**
     * Tests whether an event passes and stores the keys and buttons whose press passed.
     *
     * @param event the event of the window
     * @return {@code true} if the event passes, {@code false} otherwise
     */
    boolean accept(@NotNull InputEvent event) {
        boolean accepted = this.isOpen();

        switch (event.getType()) {
            case KEY_PRESSED -> {
                if (accepted) {
                    this.heldKeys.add(event.getKey());
                }

                return accepted;
            }
            case BUTTON_PRESSED -> {
                if (accepted) {
                    this.heldButtons.add(Objects.requireNonNull(event.findButton()));
                }

                return accepted;
            }
            case KEY_RELEASED -> {
                return this.heldKeys.remove(event.getKey());
            }
            case BUTTON_RELEASED -> {
                return this.heldButtons.remove(Objects.requireNonNull(event.findButton()));
            }
            case COMPOSITION_CANCELLED -> {
                return true;
            }
            default -> {
                return accepted;
            }
        }
    }
}
