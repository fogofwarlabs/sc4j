package org.fogofwarlabs.sc4j.engine.hook;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the hooks of one game in registration order. Lookups by point search the registrations; they are meant for {@link GameSystem#attach} and game
 * creation, not for the tick.
 */
public final class HookTable {
    private final @NotNull HookPoint<?> @NotNull [] points;
    private final @NotNull Object @NotNull [] hooks;
    private final boolean @NotNull [] owned;

    private boolean attached;
    private int attachedCount;

    /**
     * Creates a {@link HookTable} instance of created, not yet attached hooks.
     *
     * @param points the point of each hook, in registration order
     * @param hooks  the hooks, one per point entry
     * @param owned  per hook, {@code false} for a system of the game registered as a hook, which the game attaches as a system
     */
    HookTable(@NotNull HookPoint<?> @NotNull [] points, @NotNull Object @NotNull [] hooks, boolean @NotNull [] owned) {
        this.points = points;
        this.hooks  = hooks;
        this.owned  = owned;

        this.attached      = false;
        this.attachedCount = 0;
    }

    /**
     * @return the number of hooks, of every point
     */
    public int getCount() {
        return this.hooks.length;
    }

    /**
     * @return {@code true} if {@link #attach} ran, {@code false} otherwise
     */
    public boolean isAttached() {
        return this.attached;
    }

    /**
     * @return the number of hooks of every point in registration order up to the last one whose attach was called, a hook whose attach failed included
     */
    public int getAttachedCount() {
        return this.attachedCount;
    }


    /**
     * Returns one hook.
     *
     * @param index the position in registration order, of every point
     * @return the hook
     */
    public @NotNull Object get(int index) {
        return this.hooks[index];
    }

    /**
     * Returns the hooks of a point, in registration order. A point without hooks gives an empty list.
     *
     * @param <H>   the hook interface
     * @param point the point
     * @return the hooks of the point
     */
    public <H> @NotNull HookList<H> get(@NotNull HookPoint<H> point) {
        int count = 0;

        for (HookPoint<?> registered : this.points) {
            if (registered == point) {
                count++;
            }
        }

        if (count == 0) {
            return HookList.createEmpty(point);
        }

        H[] pointHooks = HookList.createArray(point, count);
        int next = 0;

        for (int index = 0; index < this.points.length; index++) {
            if (this.points[index] == point) {
                pointHooks[next++] = point.getType().cast(this.hooks[index]);
            }
        }

        return new HookList<>(point, pointHooks);
    }

    /**
     * Attaches every hook that is also a {@link GameSystem} to its game, in registration order, except a system of the game registered as a
     * hook, which the game attached as a system. The game calls this after it attached its systems. A failure of a hook's attach ends the attach; the hooks up to it, the failed one included, are counted
     * ({@link #getAttachedCount()}).
     *
     * @param game the game the hooks belong to
     * @throws IllegalStateException if the hooks are already attached
     */
    public void attach(@NotNull Game game) {
        if (this.attached) {
            throw Exceptions.newIllegalStateException("The hooks are already attached.");
        }

        this.attached = true;

        for (int index = 0; index < this.hooks.length; index++) {
            if (this.owned[index] && this.hooks[index] instanceof GameSystem system) {
                this.attachedCount = index + 1;
                system.attach(game);
            }
        }
    }
}
