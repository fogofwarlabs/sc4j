package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Selects the player of one player slot ({@link PlayerSelector#ofSlot}), whoever controls it.
 */
public final class SlotPlayerSelector implements PlayerSelector {
    private final int slotIndex;

    /**
     * Creates a {@link SlotPlayerSelector} instance.
     *
     * @param slotIndex the player slot index, at least {@code 0}
     * @throws IllegalArgumentException if the slot index is negative
     */
    SlotPlayerSelector(int slotIndex) {
        if (slotIndex < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid player slot of a trigger: {0}", slotIndex);
        }

        this.slotIndex = slotIndex;
    }

    /**
     * @return the player slot index, at least {@code 0}
     */
    public int getSlotIndex() {
        return this.slotIndex;
    }


    /**
     * Checks whether the selector names a player.
     * <p>
     * Compares the slot index of the player.
     *
     * @param context the context of the evaluation
     * @param player  the player of the game
     * @return {@code true} if the selector names the player, {@code false} otherwise
     */
    @Override
    public boolean selects(@NotNull TriggerContext context, @NotNull Player player) {
        return player.getIndex() == this.slotIndex;
    }
}
