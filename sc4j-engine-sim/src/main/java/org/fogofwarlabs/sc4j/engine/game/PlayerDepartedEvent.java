package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.DepartureCommandType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces that the participant who plays a player left the game's session. A network session puts the departure into the player's input at
 * the tick every machine agreed on, and the command runs at that tick's command point ({@link DepartureCommandType}); a replay runs it again.
 * The engine decides nothing about the player; the game's listeners do, such as with {@link GameOutcome#decide}.
 */
public final class PlayerDepartedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<PlayerDepartedEvent> TYPE = EventType.post("game.player-departed", PlayerDepartedEvent.class,
                                                                                      PlayerDepartedEvent::new, PlayerDepartedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull PlayerDepartedEvent source, @NotNull PlayerDepartedEvent target) {
        target.set(source.getPlayer());
    }


    private @Nullable Player player;

    /**
     * Creates a {@link PlayerDepartedEvent} instance that is not filled.
     */
    private PlayerDepartedEvent() {
        this.player = null;
    }

    /**
     * @return the player whose participant left
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Player getPlayer() {
        Player filled = this.player;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }


    /**
     * Fills the event.
     *
     * @param player the player whose participant left
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Player player) {
        this.checkFilling();

        this.player = player;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PlayerDepartedEvent event && event.player == this.player;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        return Objects.hashCode(this.player);
    }
}
