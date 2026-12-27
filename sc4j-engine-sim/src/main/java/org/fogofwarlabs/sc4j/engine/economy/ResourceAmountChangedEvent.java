package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces a new amount of a resource kind a player holds ({@link EconomySystem#getAmount}), after any change of the economy: a set, a spend, a
 * refund or a delivery.
 */
public final class ResourceAmountChangedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ResourceAmountChangedEvent> TYPE = EventType.post("economy.amount-changed",
                                                                                             ResourceAmountChangedEvent.class,
                                                                                             ResourceAmountChangedEvent::new,
                                                                                             ResourceAmountChangedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull ResourceAmountChangedEvent source, @NotNull ResourceAmountChangedEvent target) {
        target.set(source.getPlayer(), source.getResourceKind(), source.getPreviousAmount(), source.getAmount());
    }


    private @Nullable Player player;
    private @Nullable ResourceKind resourceKind;
    private int previousAmount;
    private int amount;

    /**
     * Creates a {@link ResourceAmountChangedEvent} instance that is not filled.
     */
    private ResourceAmountChangedEvent() {
        this.player         = null;
        this.resourceKind   = null;
        this.previousAmount = 0;
        this.amount         = 0;
    }

    /**
     * @return the player whose amount changed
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
     * @return the resource kind whose amount changed
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull ResourceKind getResourceKind() {
        ResourceKind filled = this.resourceKind;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the amount the player held before
     */
    public int getPreviousAmount() {
        return this.previousAmount;
    }

    /**
     * @return the amount the player holds now
     */
    public int getAmount() {
        return this.amount;
    }


    /**
     * Fills the event.
     *
     * @param player         the player whose amount changed
     * @param resourceKind   the resource kind whose amount changed
     * @param previousAmount the amount the player held before
     * @param amount         the amount the player holds now
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Player player, @NotNull ResourceKind resourceKind, int previousAmount, int amount) {
        this.checkFilling();

        this.player         = player;
        this.resourceKind   = resourceKind;
        this.previousAmount = previousAmount;
        this.amount         = amount;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ResourceAmountChangedEvent event &&
               event.player == this.player &&
               event.resourceKind == this.resourceKind &&
               event.previousAmount == this.previousAmount &&
               event.amount == this.amount;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.player);

        hash = combineHash(hash, this.resourceKind);
        hash = combineHash(hash, this.previousAmount);
        hash = combineHash(hash, this.amount);

        return hash;
    }
}
