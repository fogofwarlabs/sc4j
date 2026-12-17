package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Keeps the effects of the ticks that a {@link Simulation} may run again and plays them outside the ticks ({@link #play}). An effect has a
 * key: its tick, its source and its kind. The {@link Simulation} that owns the journal drives it:
 * <ul>
 *     <li>an effect submitted for the first time plays at the next play step, also before its tick is confirmed;</li>
 *     <li>after a restore ({@link Simulation#restore}), an effect submitted again with the same key is a duplicate and is skipped;</li>
 *     <li>an effect that a run again of its tick does not submit vanishes: a played effect is cancelled at the next play step
 *     ({@link TickEffect#cancel}), an unplayed one never plays;</li>
 *     <li>the effects of a confirmed tick ({@link Simulation#confirm}) are forgotten; unplayed ones still play at the next play step.</li>
 * </ul>
 * The effects of a setup tick use the tick {@link #SETUP_TICK} and are never kept. The client calls {@link #play} once per frame.
 * <p>
 * A confirmed-only effect ({@link #submitConfirmed}) is queued only once its tick is confirmed. A vanished effect with a match window
 * ({@link #submit(int, Object, Object, TickEffect, int)}) waits until the ticks that run again reach the frontier
 * ({@link Simulation#getFrontierTick()}) and the end of its window; a submit of the same source and kind at a later tick within the window takes
 * it over, and it goes on as it is.
 * <p>
 * While the journal does not present ({@link #setPresenting}), submitted effects are neither queued nor played; the journal keeps only their
 * keys while a restore may reach their tick. {@link #dropQueued} drops the queued effects that did not play.
 * <p>
 * The journal is not thread-safe.
 */
public final class TickEffects {
    /**
     * The tick of the effects of a setup tick ({@link Simulation#setupTick}), below every tick.
     */
    public static final int SETUP_TICK = -1;

    /**
     * The effect held by an entry of a tick that was not presented; it plays nothing.
     */
    private static final @NotNull TickEffect NOT_PRESENTED_EFFECT = () -> {
    };

    /**
     * Holds one submitted effect with its key.
     */
    private static final class Entry {
        private int tick;
        private final @NotNull Object source;
        private final @NotNull Object kind;

        private final boolean confirmedOnly;

        private @NotNull TickEffect effect;
        private boolean presented;
        private int matchWindow;

        private boolean current;
        private boolean played;

        private Entry(int tick, @NotNull Object source, @NotNull Object kind,
                      boolean confirmedOnly,
                      @NotNull TickEffect effect, boolean presented, int matchWindow) {
            this.tick   = tick;
            this.source = source;
            this.kind   = kind;

            this.confirmedOnly = confirmedOnly;

            this.effect      = effect;
            this.presented   = presented;
            this.matchWindow = matchWindow;

            this.current = true;
            this.played  = false;
        }

        private boolean hasKey(int tick, @NotNull Object source, @NotNull Object kind) {
            return this.tick == tick && Objects.equals(this.source, source) && Objects.equals(this.kind, kind);
        }

        /**
         * Tests whether a submit of a later tick takes this vanished effect over: the same source, kind and presenting state, at a tick within
         * the match window after the effect's own.
         */
        private boolean isMatchedBy(int tick, @NotNull Object source, @NotNull Object kind, boolean presenting) {
            return tick > this.tick &&
                   tick - this.tick <= this.matchWindow &&
                   this.presented == presenting &&
                   Objects.equals(this.source, source) &&
                   Objects.equals(this.kind, kind);
        }

        /**
         * Replaces the effect of the entry with {@link #NOT_PRESENTED_EFFECT}.
         */
        private void dropEffect() {
            this.effect    = NOT_PRESENTED_EFFECT;
            this.presented = false;
        }
    }

    private final @NotNull List<@NotNull Entry> entries;
    private final @NotNull List<@NotNull Entry> waiting;
    private final @NotNull ArrayDeque<@NotNull Entry> queue;

    private boolean presenting;

    private int confirmedTicks;

    private int playedCount;
    private int skippedCount;
    private int cancelledCount;
    private int droppedCount;
    private int takenOverCount;

    /**
     * Creates a {@link TickEffects} instance without effects that presents the ticks.
     */
    TickEffects() {
        this.entries = new ArrayList<>();
        this.waiting = new ArrayList<>();
        this.queue   = new ArrayDeque<>();

        this.presenting = true;

        this.confirmedTicks = 0;

        this.playedCount    = 0;
        this.skippedCount   = 0;
        this.cancelledCount = 0;
        this.droppedCount   = 0;
        this.takenOverCount = 0;
    }

    /**
     * @return {@code true} if the ticks that run are presented, {@code false} otherwise
     */
    public boolean isPresenting() {
        return this.presenting;
    }

    /**
     * Sets whether the following ticks are presented. An effect submitted while the journal does not present is neither queued nor played.
     * The effects queued before stay queued ({@link #dropQueued}).
     *
     * @param presenting whether the following ticks are presented
     */
    public void setPresenting(boolean presenting) {
        this.presenting = presenting;
    }

    /**
     * @return the count of confirmed ticks
     */
    public int getConfirmedTicks() {
        return this.confirmedTicks;
    }

    /**
     * @return the number of effects kept for a rollback, including those of ticks that were not presented
     */
    public int getPendingCount() {
        return this.entries.size();
    }

    /**
     * @return the number of vanished effects with a match window that wait to be taken over
     */
    public int getWaitingCount() {
        return this.waiting.size();
    }

    /**
     * @return the number of effects the next play step plays or cancels
     */
    public int getQueuedCount() {
        return this.queue.size();
    }

    /**
     * @return the number of effects played so far
     */
    public int getPlayedCount() {
        return this.playedCount;
    }

    /**
     * @return the number of effects skipped so far as duplicates of a tick that ran again
     */
    public int getSkippedCount() {
        return this.skippedCount;
    }

    /**
     * @return the number of played effects cancelled so far
     */
    public int getCancelledCount() {
        return this.cancelledCount;
    }

    /**
     * @return the number of effects dropped so far before they played, by a run again of their tick or by {@link #dropQueued}
     */
    public int getDroppedCount() {
        return this.droppedCount;
    }

    /**
     * @return the number of vanished effects with a match window that a submit of a later tick took over so far
     */
    public int getTakenOverCount() {
        return this.takenOverCount;
    }


    /**
     * Submits an effect of a tick without a match window ({@link #submit(int, Object, Object, TickEffect, int)}).
     *
     * @param tick   the tick of the effect, {@link #SETUP_TICK} for an effect of a setup tick
     * @param source the source of the effect, compared by {@link Object#equals}
     * @param kind   the kind of the effect, compared by {@link Object#equals}
     * @param effect the effect
     * @return {@code true} if the effect was queued, {@code false} if it was skipped, taken over or its tick is not presented
     */
    public boolean submit(int tick, @NotNull Object source, @NotNull Object kind, @NotNull TickEffect effect) {
        return this.submit(tick, source, kind, effect, 0);
    }

    /**
     * Submits an effect of a tick and queues it for the next play step, unless the journal holds an effect of the same key. Effects of a
     * confirmed tick or a setup tick are always queued. While the journal does not present ({@link #setPresenting}), only the key is kept.
     * <p>
     * A submit takes over a waiting effect ({@link #getWaitingCount()}) with the same source, kind and presenting state whose match window
     * covers the tick: the waiting effect moves to this tick and window and goes on as it is; the given effect is not used.
     *
     * @param tick        the tick of the effect, {@link #SETUP_TICK} for an effect of a setup tick
     * @param source      the source of the effect, compared by {@link Object#equals}
     * @param kind        the kind of the effect, compared by {@link Object#equals}
     * @param effect      the effect
     * @param matchWindow the ticks after its own within which a later submit takes the vanished effect over, {@code 0} for none
     * @return {@code true} if the effect was queued, {@code false} if it was skipped, taken over or its tick is not presented
     * @throws IllegalArgumentException if the match window is negative
     */
    public boolean submit(int tick, @NotNull Object source, @NotNull Object kind, @NotNull TickEffect effect, int matchWindow) {
        if (matchWindow < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid match window: {0}", matchWindow);
        }

        boolean kept = tick >= this.confirmedTicks;

        if (kept && (this.skipDuplicate(tick, source, kind) || this.takeOver(tick, source, kind, matchWindow))) {
            return false;
        }

        if (!this.presenting) {
            if (kept) {
                this.entries.add(new Entry(tick, source, kind, false, NOT_PRESENTED_EFFECT, false, matchWindow));
            }

            return false;
        }

        Entry submitted = new Entry(tick, source, kind, false, effect, true, matchWindow);

        if (kept) {
            this.entries.add(submitted);
        }

        this.queue.addLast(submitted);

        return true;
    }

    /**
     * Submits a confirmed-only effect of a tick as {@link #submit(int, Object, Object, TickEffect)} does, but queues it only once its tick is
     * confirmed ({@link Simulation#confirm}). An effect of a confirmed tick or a setup tick is queued at once.
     *
     * @param tick   the tick of the effect, {@link #SETUP_TICK} for an effect of a setup tick
     * @param source the source of the effect, compared by {@link Object#equals}
     * @param kind   the kind of the effect, compared by {@link Object#equals}
     * @param effect the effect
     * @return {@code true} if the effect was queued or waits for its tick's confirmation, {@code false} otherwise
     */
    public boolean submitConfirmed(int tick, @NotNull Object source, @NotNull Object kind, @NotNull TickEffect effect) {
        boolean kept = tick >= this.confirmedTicks;

        if (kept && this.skipDuplicate(tick, source, kind)) {
            return false;
        }

        if (!this.presenting) {
            if (kept) {
                this.entries.add(new Entry(tick, source, kind, true, NOT_PRESENTED_EFFECT, false, 0));
            }

            return false;
        }

        Entry submitted = new Entry(tick, source, kind, kept, effect, true, 0);

        if (kept) {
            this.entries.add(submitted);
        } else {
            this.queue.addLast(submitted);
        }

        return true;
    }

    /**
     * Marks the kept effect of a key current again and counts the skip.
     */
    private boolean skipDuplicate(int tick, @NotNull Object source, @NotNull Object kind) {
        for (Entry entry : this.entries) {
            if (entry.hasKey(tick, source, kind)) {
                entry.current = true;
                this.skippedCount++;

                return true;
            }
        }

        return false;
    }

    /**
     * Moves the first waiting effect that the submit matches to the submit's tick.
     */
    private boolean takeOver(int tick, @NotNull Object source, @NotNull Object kind, int matchWindow) {
        for (int index = 0; index < this.waiting.size(); index++) {
            Entry entry = this.waiting.get(index);

            if (!entry.isMatchedBy(tick, source, kind, this.presenting)) {
                continue;
            }

            this.waiting.remove(index);

            entry.tick        = tick;
            entry.matchWindow = matchWindow;
            entry.current     = true;

            this.entries.add(entry);
            this.takenOverCount++;

            return true;
        }

        return false;
    }

    /**
     * Plays the queued effects and cancels the vanished played ones, in queue order. Call it outside the ticks. An effect leaves the queue
     * before it plays, so after an exception the next play step goes on with the following effects.
     *
     * @return the number of effects that played
     */
    public int play() {
        int played = 0;

        while (!this.queue.isEmpty()) {
            Entry entry = this.queue.removeFirst();

            if (entry.played) {
                this.cancelledCount++;
                entry.effect.cancel();

                continue;
            }

            entry.played = true;
            this.playedCount++;
            played++;
            entry.effect.play();
        }

        return played;
    }

    /**
     * Drops the queued effects that did not play and the confirmed-only effects that wait for their tick's confirmation. The journal keeps
     * their keys as effects of ticks that were not presented. Queued cancels stay.
     *
     * @return the number of effects dropped
     */
    public int dropQueued() {
        int dropped = 0;

        for (Iterator<Entry> iterator = this.queue.iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();

            if (entry.played) {
                continue;
            }

            iterator.remove();
            entry.dropEffect();
            dropped++;
        }

        for (Entry entry : this.entries) {
            if (entry.confirmedOnly && entry.presented && !entry.played) {
                entry.dropEffect();
                dropped++;
            }
        }

        this.droppedCount += dropped;

        return dropped;
    }

    /**
     * Marks the effects of the ticks from a tick on as not current. A marked effect that the run again does not submit vanishes at the end of
     * its tick.
     *
     * @param tick the first tick that runs again
     */
    void rollback(int tick) {
        for (Entry entry : this.entries) {
            if (entry.tick >= tick) {
                entry.current = false;
            }
        }
    }

    /**
     * Ends a run of a tick. The marked effects of the tick that were not submitted again vanish; those with a match window wait instead. Once
     * the run reaches the frontier, the waiting effects whose window ends at the tick or before vanish.
     *
     * @param tick         the tick that ran
     * @param frontierTick the frontier after the run ({@link Simulation#getFrontierTick()})
     */
    void endTick(int tick, int frontierTick) {
        for (Iterator<Entry> iterator = this.entries.iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();

            if (entry.tick != tick || entry.current) {
                continue;
            }

            iterator.remove();

            if (entry.matchWindow > 0) {
                this.waiting.add(entry);
            } else {
                this.vanish(entry);
            }
        }

        if (tick + 1 >= frontierTick) {
            this.resolveWaiting(tick);
        }
    }

    /**
     * Confirms the ticks below a count and forgets their effects. Their confirmed-only effects are queued in tick order, in submission order
     * within a tick. Waiting effects keep waiting.
     *
     * @param ticks the number of ticks confirmed so far
     */
    void confirm(int ticks) {
        if (ticks <= this.confirmedTicks) {
            return;
        }

        this.confirmedTicks = ticks;

        List<Entry> released = null;

        for (Iterator<Entry> iterator = this.entries.iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();

            if (entry.tick >= ticks) {
                continue;
            }

            iterator.remove();

            if (entry.confirmedOnly && entry.presented && !entry.played) {
                if (released == null) {
                    released = new ArrayList<>();
                }

                released.add(entry);
            }
        }

        if (released != null) {
            released.sort(Comparator.comparingInt(entry -> entry.tick));
            this.queue.addAll(released);
        }
    }

    /**
     * Drops the course after the game's tick: the waiting effects vanish.
     */
    void dropCourse() {
        for (Entry entry : this.waiting) {
            this.vanish(entry);
        }

        this.waiting.clear();
    }

    /**
     * Lets every waiting effect whose match window ends at a tick or before vanish, in waiting order.
     */
    private void resolveWaiting(int tick) {
        for (Iterator<Entry> iterator = this.waiting.iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();

            if (entry.tick + entry.matchWindow > tick) {
                continue;
            }

            iterator.remove();
            this.vanish(entry);
        }
    }

    /**
     * Lets an effect vanish: queues the cancel of a played effect or takes an unplayed one off the queue. An effect that was not presented is
     * forgotten.
     */
    private void vanish(@NotNull Entry entry) {
        if (!entry.presented) {
            return;
        }

        if (entry.played) {
            this.queue.addLast(entry);
        } else {
            this.queue.remove(entry);
            this.droppedCount++;
        }
    }
}
