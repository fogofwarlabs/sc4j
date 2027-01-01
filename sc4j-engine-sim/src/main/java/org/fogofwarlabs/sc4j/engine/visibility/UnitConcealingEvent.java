package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks whether a unit is concealed and which players detect it, once per unit in each visibility phase of {@link StandardVisibilitySystem}. The
 * system fills the values it decided from cloaking and detectors: a cloaked unit is concealed and detected by the vision recipients of the
 * owners of the detectors that reach it, another unit is not concealed and detected by nobody. A listener changes them
 * ({@link #setConcealed}, {@link #setDetectingPlayers}), and a later listener may change them again.
 * <p>
 * The system collects the detectors and their detection ranges at the start of the phase, after the sight of every unit was updated: a listener
 * that makes a unit a detector or changes a detection range takes effect in the next phase.
 * <p>
 * A concealed unit is seen only by its owner, the players its owner shares its vision with and the detecting players
 * ({@link VisibilitySystem#isDetected}); the detecting players of a unit that is not concealed change nothing. The system keeps the values until
 * its next phase.
 */
public final class UnitConcealingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<UnitConcealingEvent> TYPE = EventType.pre("visibility.unit-concealing", UnitConcealingEvent.class,
                                                                                     UnitConcealingEvent::new);

    private @Nullable Unit unit;

    private boolean concealed;
    private @Nullable PlayerSet detectingPlayers;

    /**
     * Creates a {@link UnitConcealingEvent} instance that is not filled.
     */
    private UnitConcealingEvent() {
        this.unit = null;

        this.concealed        = false;
        this.detectingPlayers = null;
    }

    /**
     * @return the unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getUnit() {
        Unit filled = this.unit;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return {@code true} if the unit is concealed, {@code false} otherwise
     */
    public boolean isConcealed() {
        return this.concealed;
    }

    /**
     * Sets whether the unit is concealed.
     *
     * @param concealed whether the unit is concealed
     * @throws IllegalStateException if no dispatch of the event runs
     */
    public void setConcealed(boolean concealed) {
        this.checkDispatching();

        this.concealed = concealed;
    }

    /**
     * @return the players that detect the unit, sized to the player count of the game
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull PlayerSet getDetectingPlayers() {
        PlayerSet filled = this.detectingPlayers;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * Sets the players that detect the unit.
     *
     * @param detectingPlayers the players, sized to the player count of the game
     * @throws IllegalArgumentException if the set has another player count than the filled one
     * @throws IllegalStateException    if no dispatch of the event runs
     */
    public void setDetectingPlayers(@NotNull PlayerSet detectingPlayers) {
        this.checkDispatching();

        if (detectingPlayers.getPlayerCount() != this.getDetectingPlayers().getPlayerCount()) {
            throw Exceptions.newIllegalArgumentException("The detecting players hold {0} players; the game has {1}.",
                                                         detectingPlayers.getPlayerCount(), this.getDetectingPlayers().getPlayerCount());
        }

        this.detectingPlayers = detectingPlayers;
    }


    /**
     * Fills the event.
     *
     * @param unit             the unit
     * @param concealed        whether the unit is concealed without an answer
     * @param detectingPlayers the players that detect the unit without an answer, sized to the player count of the game
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@NotNull Unit unit, boolean concealed, @NotNull PlayerSet detectingPlayers) {
        this.checkFilling();

        this.unit = unit;

        this.concealed        = concealed;
        this.detectingPlayers = detectingPlayers;
    }
}
