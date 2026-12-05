package org.fogofwarlabs.sc4j.engine.client.cursor;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names what the pointer is over or about to do, which chooses the cursor picture ({@link CursorSet}): an open key, compared by identity. The
 * engine contexts are the constants of this class; a game adds its own ({@link #of}), for example gather, repair or an ability's target, each
 * with the context it falls back to. A context without its own picture shows the picture of its fallback: a diagonal scroll falls back to its
 * vertical scroll, an invalid site to a site, every other engine context to {@link #NORMAL}.
 */
public final class CursorContext {
    /**
     * Nothing in particular: the arrow.
     */
    public static final @NotNull CursorContext NORMAL = new CursorContext("normal", null);
    /**
     * Over a unit of the local player or of a player on its team.
     */
    public static final @NotNull CursorContext HOVER_FRIEND = new CursorContext("hover-friend", NORMAL);
    /**
     * Over a unit of a player on another team.
     */
    public static final @NotNull CursorContext HOVER_ENEMY = new CursorContext("hover-enemy", NORMAL);
    /**
     * Over a unit of a neutral player, for example a resource.
     */
    public static final @NotNull CursorContext HOVER_NEUTRAL = new CursorContext("hover-neutral", NORMAL);
    /**
     * A targeted action waits for its target; a cursor set may give the waiting order type its own picture, for example move or attack.
     */
    public static final @NotNull CursorContext TARGET = new CursorContext("target", NORMAL);
    /**
     * A building waits for its site, and the pointed site is buildable.
     */
    public static final @NotNull CursorContext PLACE = new CursorContext("place", NORMAL);
    /**
     * A building waits for its site, and the pointed site is not buildable.
     */
    public static final @NotNull CursorContext PLACE_INVALID = new CursorContext("place-invalid", PLACE);
    /**
     * The pointer at the top edge scrolls the view up.
     */
    public static final @NotNull CursorContext SCROLL_UP = new CursorContext("scroll-up", NORMAL);
    /**
     * The pointer at the bottom edge scrolls the view down.
     */
    public static final @NotNull CursorContext SCROLL_DOWN = new CursorContext("scroll-down", NORMAL);
    /**
     * The pointer at the left edge scrolls the view left.
     */
    public static final @NotNull CursorContext SCROLL_LEFT = new CursorContext("scroll-left", NORMAL);
    /**
     * The pointer at the right edge scrolls the view right.
     */
    public static final @NotNull CursorContext SCROLL_RIGHT = new CursorContext("scroll-right", NORMAL);
    /**
     * The pointer in the top-left corner scrolls the view up and left.
     */
    public static final @NotNull CursorContext SCROLL_UP_LEFT = new CursorContext("scroll-up-left", SCROLL_UP);
    /**
     * The pointer in the top-right corner scrolls the view up and right.
     */
    public static final @NotNull CursorContext SCROLL_UP_RIGHT = new CursorContext("scroll-up-right", SCROLL_UP);
    /**
     * The pointer in the bottom-left corner scrolls the view down and left.
     */
    public static final @NotNull CursorContext SCROLL_DOWN_LEFT = new CursorContext("scroll-down-left", SCROLL_DOWN);
    /**
     * The pointer in the bottom-right corner scrolls the view down and right.
     */
    public static final @NotNull CursorContext SCROLL_DOWN_RIGHT = new CursorContext("scroll-down-right", SCROLL_DOWN);

    private static final int CENTERED = 0;

    /**
     * Creates a {@link CursorContext} instance of a game: a new key, distinct from every other context, even one of the same name.
     *
     * @param name     the name, for diagnostics
     * @param fallback the context whose picture is shown when this context has none, for example {@link #NORMAL}
     * @return the created {@link CursorContext} instance
     */
    public static @NotNull CursorContext of(@NotNull String name, @NotNull CursorContext fallback) {
        return new CursorContext(name, fallback);
    }

    /**
     * Returns the scroll context of an edge scroll direction.
     *
     * @param horizontal {@code -1} for left, {@code 1} for right, {@code 0} for neither
     * @param vertical   {@code -1} for up, {@code 1} for down, {@code 0} for neither
     * @return the scroll context, or {@code null} if both directions are {@code 0}
     */
    public static @Nullable CursorContext ofScroll(int horizontal, int vertical) {
        if (vertical < CENTERED) {
            return horizontal < CENTERED ? SCROLL_UP_LEFT : horizontal > CENTERED ? SCROLL_UP_RIGHT : SCROLL_UP;
        }

        if (vertical > CENTERED) {
            return horizontal < CENTERED ? SCROLL_DOWN_LEFT : horizontal > CENTERED ? SCROLL_DOWN_RIGHT : SCROLL_DOWN;
        }

        return horizontal < CENTERED ? SCROLL_LEFT : horizontal > CENTERED ? SCROLL_RIGHT : null;
    }


    private final @NotNull String name;
    private final @Nullable CursorContext fallback;

    private CursorContext(@NotNull String name, @Nullable CursorContext fallback) {
        this.name     = name;
        this.fallback = fallback;
    }

    /**
     * @return the name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the context whose picture is shown when this context has none, or {@code null} for {@link #NORMAL}
     */
    public @Nullable CursorContext getFallback() {
        return this.fallback;
    }

    /**
     * @return the name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
