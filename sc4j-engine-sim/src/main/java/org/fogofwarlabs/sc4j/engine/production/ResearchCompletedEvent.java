package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventCopier;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Announces that a producer completed a research: a tech the player now has, or the next level of an upgrade.
 */
public final class ResearchCompletedEvent extends PostEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<ResearchCompletedEvent> TYPE = EventType.post("research.completed", ResearchCompletedEvent.class,
                                                                                         ResearchCompletedEvent::new, ResearchCompletedEvent::copy);

    /**
     * Copies the values of a published event into a copy ({@link EventCopier}).
     */
    private static void copy(@NotNull ResearchCompletedEvent source, @NotNull ResearchCompletedEvent target) {
        target.set(source.getProducer(), source.getPlayer(), source.getResearch(), source.getLevel());
    }


    private @Nullable Unit producer;
    private @Nullable Player player;
    private @Nullable ContentType research;

    private int level;

    /**
     * Creates a {@link ResearchCompletedEvent} instance that is not filled.
     */
    private ResearchCompletedEvent() {
        this.producer = null;
        this.player   = null;
        this.research = null;

        this.level = 0;
    }

    /**
     * @return the producing unit
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull Unit getProducer() {
        Unit filled = this.producer;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the player who gained the research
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
     * @return the completed tech or upgrade
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull ContentType getResearch() {
        ContentType filled = this.research;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the level the player now has, {@code 1} for a tech
     */
    public int getLevel() {
        return this.level;
    }


    /**
     * Fills the event.
     *
     * @param producer the producing unit
     * @param player   the player who gained the research
     * @param research the completed tech or upgrade
     * @param level    the level the player now has, {@code 1} for a tech
     * @throws IllegalStateException if the event is not open for filling
     */
    public void set(@NotNull Unit producer, @NotNull Player player, @NotNull ContentType research, int level) {
        this.checkFilling();

        this.producer = producer;
        this.player   = player;
        this.research = research;

        this.level = level;
    }


    /**
     * @param other the object to compare with
     * @return {@code true} if the other object is an event of the same class with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ResearchCompletedEvent event &&
               event.producer == this.producer &&
               event.player == this.player &&
               event.research == this.research &&
               event.level == this.level;
    }

    /**
     * @return the hash of the values
     */
    @Override
    public int hashCode() {
        int hash = Objects.hashCode(this.producer);

        hash = combineHash(hash, this.player);
        hash = combineHash(hash, this.research);
        hash = combineHash(hash, this.level);

        return hash;
    }
}
