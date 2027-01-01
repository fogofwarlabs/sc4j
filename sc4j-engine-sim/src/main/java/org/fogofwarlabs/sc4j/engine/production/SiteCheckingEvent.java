package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PreEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks whether a site that the placement rules found placeable takes a building, so a game adds refusals of its own rules
 * ({@link #setRefusal}). The placement rules fill the builder, the building type, the site and the viewer; a later listener may set another
 * refusal or clear it.
 * <p>
 * Every caller publishes through {@link #askListeners}; the checks before it belong to the caller. Previews between ticks publish the event too,
 * so its listeners change no state and draw no random value.
 */
public final class SiteCheckingEvent extends PreEvent {
    /**
     * The type of the event.
     */
    public static final @NotNull EventType<SiteCheckingEvent> TYPE = EventType.pre("construction.site-checking", SiteCheckingEvent.class,
                                                                                   SiteCheckingEvent::new);

    /**
     * Asks the listeners of a channel whether a placeable site takes a building; with no enabled listener the event is not filled.
     *
     * @param channel the channel of {@link #TYPE} of the game
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param viewer  the player whose view counts, or {@code null} for every unit
     * @return {@link ActionVerdict#ALLOWED} if no listener refused the site, else the refusal
     */
    public static @NotNull ActionVerdict askListeners(@NotNull EventChannel<SiteCheckingEvent> channel, @Nullable Unit builder,
                                                      @NotNull UnitType type, int x, int y, @Nullable Player viewer) {
        if (!channel.isListened()) {
            return ActionVerdict.ALLOWED;
        }

        SiteCheckingEvent event = channel.prepare();

        event.reset(builder, type, x, y, viewer);
        channel.publish(event);

        ActionVerdict refusal = event.findRefusal();

        return refusal != null ? refusal : ActionVerdict.ALLOWED;
    }

    private @Nullable Unit builder;
    private @Nullable UnitType type;

    private int x;
    private int y;

    private @Nullable Player viewer;
    private @Nullable ActionVerdict refusal;

    /**
     * Creates a {@link SiteCheckingEvent} instance that is not filled.
     */
    private SiteCheckingEvent() {
        this.builder = null;
        this.type    = null;

        this.x = 0;
        this.y = 0;

        this.viewer  = null;
        this.refusal = null;
    }

    /**
     * @return the unit that places the building, or {@code null} for a site without builder
     */
    public @Nullable Unit findBuilder() {
        return this.builder;
    }

    /**
     * @return the building type
     * @throws IllegalStateException if the event is not filled
     */
    public @NotNull UnitType getType() {
        UnitType filled = this.type;

        if (filled == null) {
            throw Exceptions.newIllegalStateException("The event {0} is not filled.", TYPE);
        }

        return filled;
    }

    /**
     * @return the x coordinate of the site's center
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the y coordinate of the site's center
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the player whose view counts, or {@code null} for every unit
     */
    public @Nullable Player findViewer() {
        return this.viewer;
    }

    /**
     * @return the refusal a listener set, or {@code null} if the site takes the building
     */
    public @Nullable ActionVerdict findRefusal() {
        return this.refusal;
    }

    /**
     * Refuses the site with a verdict, such as a site refusal of the game's own rules ({@link ActionVerdict#ofSiteRefusal}), or clears the
     * refusal with {@code null}; a later listener may set another refusal or clear it.
     *
     * @param refusal why the site is refused, or {@code null} to clear the refusal
     * @throws IllegalArgumentException if the verdict refuses nothing
     * @throws IllegalStateException    if no dispatch of the event runs
     */
    public void setRefusal(@Nullable ActionVerdict refusal) {
        this.checkDispatching();

        if (refusal != null && refusal.isAllowed()) {
            throw Exceptions.newIllegalArgumentException("The verdict {0} refuses nothing.", refusal);
        }

        this.refusal = refusal;
    }

    /**
     * @return {@code true} if a listener refused the site, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.refusal != null;
    }

    /**
     * Fills the event and clears the refusal.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param viewer  the player whose view counts, or {@code null} for every unit
     * @throws IllegalStateException if the event is not open for filling
     */
    public void reset(@Nullable Unit builder, @NotNull UnitType type, int x, int y, @Nullable Player viewer) {
        this.checkFilling();

        this.builder = builder;
        this.type    = type;

        this.x = x;
        this.y = y;

        this.viewer  = viewer;
        this.refusal = null;
    }
}
