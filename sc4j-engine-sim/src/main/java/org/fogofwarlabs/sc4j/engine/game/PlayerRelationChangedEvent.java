package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces that how a player treats another player changed ({@link PlayerRelations#setRelation}) or whether it shares its vision with the
 * other player ({@link PlayerRelations#setSharedVision}). The event holds both values of the pair after the change; the other player's
 * relation to the player is not part of it.
 */
public final class PlayerRelationChangedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<PlayerRelationChangedEvent> TYPE = EventType.post("game.player-relation-changed",
                                                                                             PlayerRelationChangedEvent.class,
                                                                                             PlayerRelationChangedEvent::new,
                                                                                             PlayerRelationChangedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull PlayerRelationChangedEvent source, @NotNull PlayerRelationChangedEvent target) {
        target.set(source.getPlayer(), source.getOtherPlayer(), source.getRelation(), source.isVisionShared());
    }


    private @Nullable Player player;
    private @Nullable Player otherPlayer;

    private @Nullable PlayerRelation relation;
    private boolean visionShared;

    /**
     * Creates a {@link PlayerRelationChangedEvent} instance that is not filled.
     */
    private PlayerRelationChangedEvent() {
        this.player      = null;
        this.otherPlayer = null;

        this.relation     = null;
        this.visionShared = false;
    }

    /**
     * @return the player whose relation or shared vision changed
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
     * @return the other player of the pair
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Player getOtherPlayer() {
        Player filled = this.otherPlayer;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return how the player treats the other player now
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull PlayerRelation getRelation() {
        PlayerRelation filled = this.relation;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return {@code true} if the player shares its vision with the other player now, {@code false} otherwise
     */
    public boolean isVisionShared() {
        return this.visionShared;
    }


    /**
     * Fills the event.
     *
     * @param player       the player whose relation or shared vision changed
     * @param otherPlayer  the other player of the pair
     * @param relation     how the player treats the other player now
     * @param visionShared whether the player shares its vision with the other player now
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Player player, @NotNull Player otherPlayer, @NotNull PlayerRelation relation, boolean visionShared) {
        this.checkFilling();

        this.player      = player;
        this.otherPlayer = otherPlayer;

        this.relation     = relation;
        this.visionShared = visionShared;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PlayerRelationChangedEvent event &&
               event.player == this.player &&
               event.otherPlayer == this.otherPlayer &&
               event.relation == this.relation &&
               event.visionShared == this.visionShared;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.player);

        hash = combineHash(hash, this.otherPlayer);
        hash = combineHash(hash, this.relation);
        hash = combineHash(hash, this.visionShared);

        return hash;
    }
}
