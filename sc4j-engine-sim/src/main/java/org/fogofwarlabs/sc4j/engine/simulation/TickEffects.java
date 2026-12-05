package org.fogofwarlabs.sc4j.engine.simulation;

import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Keeps the effects of the ticks that a simulation may still run again, so that a rollback neither plays an effect twice nor keeps one its
 * new run no longer has, and plays them outside the simulation's ticks. Every effect carries a key: its tick, its source (for example a unit)
 * and its kind (for example a sound name). The producer submits each effect of a tick after the tick ran ({@link #submit}), usually from a
 * {@link TickListener}; the journal keeps it until the client's play step ({@link #play}), which the client calls after its driver's ticks
 * returned, so that no effect plays, and no effect fails, inside a tick. The {@link Simulation} that owns the journal drives the rest:
 * <ul>
 *     <li>an effect submitted for the first time plays at the next play step, even while its tick is not confirmed yet;</li>
 *     <li>a restore of the game to an earlier tick ({@link Simulation#restore}) marks the effects of the ticks that run again; an effect
 *     submitted again with the same key is a duplicate and is skipped;</li>
 *     <li>once a tick ran again, its marked effects that were not submitted again vanished: those that played are cancelled at the next play
 *     step ({@link TickEffect#cancel}), those that did not play yet never play; both are forgotten;</li>
 *     <li>once a tick is confirmed ({@link Simulation#confirm}), no restore reaches it, and its effects are forgotten; those that did not play
 *     yet still play at the next play step.</li>
 * </ul>
 * A driver that never rolls back (a local game, a turn-based network game) confirms each tick after it ran, so every effect simply plays at
 * the next play step. The effects of a setup tick, which runs once before the first tick ({@link TickListener#onSetupTick}), are submitted
 * with the tick {@link #SETUP_TICK}: the journal never keeps them and plays them at the next play step. Presentation that is rebuilt from
 * the game state every tick needs no journal. A journal whose effects no play step plays keeps them, so a client that submits effects calls
 * {@link #play} once per frame.
 * <p>
 * A client that runs ticks without presenting them, such as the ticks of a seek or of a fast forward, switches the journal off for them
 * ({@link #setPresenting}): the effects of those ticks are neither queued nor played, so presenting resumes without a burst of them. While a
 * restore may still reach such a tick, the journal keeps only the key of each of its effects: a run again of the tick skips the effect as a
 * duplicate, presented or not, and forgets it without a cancel if its new run no longer has it. A client that skips the effects queued so far
 * drops those that did not play yet ({@link #dropQueued}); the journal then keeps them as effects of ticks that were not presented.
 * <p>
 * The journal is not thread-safe; the simulation, the producer and the play step use it on the game's thread.
 */
public final class TickEffects {
    /**
     * The tick of the effects of a setup tick ({@link Simulation#setupTick}): below every tick, so that the journal plays them at the next play
     * step and never keeps them for a restore.
     */
    public static final int SETUP_TICK = -1;

    /**
     * The effect an entry of a tick that was not presented holds in place of its own, so that the journal keeps only its key: it plays nothing.
     */
    private static final @NotNull TickEffect NOT_PRESENTED_EFFECT = () -> {
    };

    /**
     * Holds one submitted effect with its key.
     */
    private static final class Entry {
        private final int tick;
        private final @NotNull Object source;
        private final @NotNull Object kind;

        private @NotNull TickEffect effect;
        private boolean presented;

        private boolean current;
        private boolean played;

        private Entry(int tick, @NotNull Object source, @NotNull Object kind, @NotNull TickEffect effect, boolean presented) {
            this.tick   = tick;
            this.source = source;
            this.kind   = kind;

            this.effect    = effect;
            this.presented = presented;

            this.current = true;
            this.played  = false;
        }

        private boolean hasKey(int tick, @NotNull Object source, @NotNull Object kind) {
            return this.tick == tick && Objects.equals(this.source, source) && Objects.equals(this.kind, kind);
        }

        /**
         * Keeps the entry as one of a tick that was not presented: its key without its effect.
         */
        private void dropEffect() {
            this.effect    = NOT_PRESENTED_EFFECT;
            this.presented = false;
        }
    }

    private final @NotNull List<@NotNull Entry> entries;
    private final @NotNull ArrayDeque<@NotNull Entry> queue;

    private boolean presenting;

    private int confirmedTicks;

    private int playedCount;
    private int skippedCount;
    private int cancelledCount;
    private int droppedCount;

    /**
     * Creates a {@link TickEffects} instance without effects, before the first tick, that presents the ticks. The simulation creates its
     * journal.
     */
    TickEffects() {
        this.entries = new ArrayList<>();
        this.queue   = new ArrayDeque<>();

        this.presenting = true;

        this.confirmedTicks = 0;

        this.playedCount    = 0;
        this.skippedCount   = 0;
        this.cancelledCount = 0;
        this.droppedCount   = 0;
    }

    /**
     * @return {@code true} if the ticks that run now are presented, so that their effects play at the play step, {@code false} otherwise
     */
    public boolean isPresenting() {
        return this.presenting;
    }

    /**
     * Sets whether the client presents the ticks that run from now on, as the class description says: an effect submitted while the journal
     * does not present is neither queued nor played, and only its key is kept while a restore may reach its tick. The effects queued before
     * stay queued and play at the next play step, unless the client drops them ({@link #dropQueued}).
     *
     * @param presenting whether the ticks that run from now on are presented
     */
    public void setPresenting(boolean presenting) {
        this.presenting = presenting;
    }

    /**
     * @return the ticks confirmed so far: the effects of the ticks below this count are final
     */
    public int getConfirmedTicks() {
        return this.confirmedTicks;
    }

    /**
     * @return the effects kept for a rollback: submitted, of ticks not confirmed yet, those of ticks that were not presented included
     */
    public int getPendingCount() {
        return this.entries.size();
    }

    /**
     * @return the effects the next play step plays or cancels
     */
    public int getQueuedCount() {
        return this.queue.size();
    }

    /**
     * @return the effects played so far
     */
    public int getPlayedCount() {
        return this.playedCount;
    }

    /**
     * @return the effects skipped so far as duplicates of a tick that ran again
     */
    public int getSkippedCount() {
        return this.skippedCount;
    }

    /**
     * @return the played effects cancelled so far because a tick that ran again no longer had them
     */
    public int getCancelledCount() {
        return this.cancelledCount;
    }

    /**
     * @return the effects dropped so far before they played: because a tick that ran again no longer had them, or by {@link #dropQueued}
     */
    public int getDroppedCount() {
        return this.droppedCount;
    }


    /**
     * Submits an effect of a tick: queues it for the next play step unless the journal holds an effect of the same key, which a run of the
     * tick before the rollback submitted. Within one run of a tick, a second effect of the same key is skipped too. The journal holds no effect
     * of a confirmed tick or of a setup tick, so each of their effects is queued. The effect does not play here: it plays at the next play step,
     * possibly after later ticks, so it takes the values it shows now ({@link TickEffect}). While the journal does not present the ticks
     * ({@link #setPresenting}), an effect that is not a duplicate is neither queued nor played; the journal keeps only its key, for a tick a
     * restore may reach.
     *
     * @param tick   the tick of the effect, {@link #SETUP_TICK} for an effect of a setup tick
     * @param source the source of the effect, compared by {@link Object#equals}
     * @param kind   the kind of the effect, compared by {@link Object#equals}
     * @param effect the effect
     * @return {@code true} if the effect was queued, {@code false} if it was skipped or its tick is not presented
     */
    public boolean submit(int tick, @NotNull Object source, @NotNull Object kind, @NotNull TickEffect effect) {
        boolean kept = tick >= this.confirmedTicks;

        if (kept) {
            for (Entry entry : this.entries) {
                if (entry.hasKey(tick, source, kind)) {
                    entry.current = true;
                    this.skippedCount++;

                    return false;
                }
            }
        }

        if (!this.presenting) {
            if (kept) {
                this.entries.add(new Entry(tick, source, kind, NOT_PRESENTED_EFFECT, false));
            }

            return false;
        }

        Entry submitted = new Entry(tick, source, kind, effect, true);

        if (kept) {
            this.entries.add(submitted);
        }

        this.queue.addLast(submitted);

        return true;
    }

    /**
     * Plays the effects submitted since the last play step and cancels the played effects that a tick run again no longer has, in the order the
     * ticks gave them. The client calls it after its driver's ticks returned, outside every tick. An effect leaves the queue before it plays or
     * is cancelled, so an exception of one reaches the caller and the next play step goes on with the effects after it.
     *
     * @return the effects that played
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
     * Drops the effects queued for the next play step that did not play yet, for a client that skips the effects submitted so far, such as
     * those of setup ticks it does not present: they never play, and while a restore may still reach their tick the journal keeps only their
     * keys, as effects of a tick that was not presented. The cancels of played effects stay queued.
     *
     * @return the effects dropped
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

        this.droppedCount += dropped;

        return dropped;
    }

    /**
     * Marks the effects of the ticks from a tick on, which run again after a rollback: an effect that their new run submits again is a
     * duplicate, one that it does not submit is dropped at the end of its tick.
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
     * Ends a run of a tick: forgets the effects of the tick that a rollback marked and its new run did not submit again, queues the cancel of
     * those that played in the order they were submitted and takes those that did not play yet off the queue. Those submitted while the journal
     * did not present, and those dropped unplayed ({@link #dropQueued}), are forgotten without a cancel.
     *
     * @param tick the tick that ran
     */
    void endTick(int tick) {
        for (Iterator<Entry> iterator = this.entries.iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();

            if (entry.tick != tick || entry.current) {
                continue;
            }

            iterator.remove();

            if (!entry.presented) {
                continue;
            }

            if (entry.played) {
                this.queue.addLast(entry);
            } else {
                this.queue.remove(entry);
                this.droppedCount++;
            }
        }
    }

    /**
     * Confirms the ticks below a count: no rollback reaches them any more, so their effects are final and forgotten; those that did not play
     * yet still play at the next play step.
     *
     * @param ticks the ticks confirmed so far
     */
    void confirm(int ticks) {
        if (ticks <= this.confirmedTicks) {
            return;
        }

        this.confirmedTicks = ticks;
        this.entries.removeIf(entry -> entry.tick < ticks);
    }
}
