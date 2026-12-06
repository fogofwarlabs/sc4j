package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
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
 * A confirmed-only effect ({@link #submitConfirmed}), such as an outcome screen, follows the same rules but is queued only once its tick is
 * confirmed, so that no effect of a run that a restore discards plays. An effect submitted with a match window
 * ({@link #submit(int, Object, Object, TickEffect, int)}), such as a long sound, that vanished from its tick waits until the re-simulation
 * reached the frontier, the first tick that did not run since the last drop of the course ({@link Simulation#dropCourse}), and the last tick
 * of its window ran: a submit of the same source and kind at a later tick within the window takes it over, also past the frontier, so that it
 * goes on playing, neither cancelled nor started again; an effect that no submit took over vanishes then.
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
         * Tests whether a submit of a later tick takes this vanished effect over: the same source and kind, a tick after the effect's own within
         * its match window, and the same presenting state.
         */
        private boolean isMatchedBy(int tick, @NotNull Object source, @NotNull Object kind, boolean presenting) {
            return tick > this.tick &&
                   tick - this.tick <= this.matchWindow &&
                   this.presented == presenting &&
                   Objects.equals(this.source, source) &&
                   Objects.equals(this.kind, kind);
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
    private final @NotNull List<@NotNull Entry> waiting;
    private final @NotNull ArrayDeque<@NotNull Entry> queue;

    private boolean presenting;

    private int confirmedTicks;
    private int frontierTick;

    private int playedCount;
    private int skippedCount;
    private int cancelledCount;
    private int droppedCount;
    private int movedCount;

    /**
     * Creates a {@link TickEffects} instance without effects, before the first tick, that presents the ticks. The simulation creates its
     * journal.
     */
    TickEffects() {
        this.entries = new ArrayList<>();
        this.waiting = new ArrayList<>();
        this.queue   = new ArrayDeque<>();

        this.presenting = true;

        this.confirmedTicks = 0;
        this.frontierTick   = 0;

        this.playedCount    = 0;
        this.skippedCount   = 0;
        this.cancelledCount = 0;
        this.droppedCount   = 0;
        this.movedCount     = 0;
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
     * @return the frontier: the first tick that never ran since the last drop of the course ({@link #dropCourse})
     */
    public int getFrontierTick() {
        return this.frontierTick;
    }

    /**
     * @return the effects kept for a rollback: submitted, of ticks not confirmed yet, those of ticks that were not presented and confirmed-only
     *         effects that wait for their tick's confirmation included
     */
    public int getPendingCount() {
        return this.entries.size();
    }

    /**
     * @return the effects with a match window that vanished from their tick and wait until the re-simulation reached the frontier and their window
     */
    public int getWaitingCount() {
        return this.waiting.size();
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
     * @return the vanished effects with a match window that a submit of a later tick took over so far
     */
    public int getMovedCount() {
        return this.movedCount;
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
     * Submits an effect of a tick: queues it for the next play step unless the journal holds an effect of the same key, which a run of the
     * tick before the rollback submitted. Within one run of a tick, a second effect of the same key is skipped too. The journal holds no effect
     * of a confirmed tick or of a setup tick, so each of their effects is queued. The effect does not play here: it plays at the next play step,
     * possibly after later ticks, so it takes the values it shows now ({@link TickEffect}). While the journal does not present the ticks
     * ({@link #setPresenting}), an effect that is not a duplicate is neither queued nor played; the journal keeps only its key, for a tick a
     * restore may reach.
     * <p>
     * An effect that is not a duplicate takes over a vanished effect that waits ({@link #getWaitingCount()}) with the same source and kind, an
     * earlier tick within that effect's match window and the same presenting state: the waiting effect moves to this tick with this match window
     * and goes on as it is, playing or queued, and the given effect is not used. Without such an effect, an effect with a match window that a
     * later run of its tick no longer submits waits until the re-simulation reached the frontier and the last tick of its window ran, for a
     * submit that takes it over.
     *
     * @param tick        the tick of the effect, {@link #SETUP_TICK} for an effect of a setup tick
     * @param source      the source of the effect, compared by {@link Object#equals}
     * @param kind        the kind of the effect, compared by {@link Object#equals}
     * @param effect      the effect
     * @param matchWindow the ticks after its own within which a later submit of the same source and kind takes the effect over when a run again
     *                    of its tick no longer has it, {@code 0} for none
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
     * Submits a confirmed-only effect of a tick, such as an outcome screen: as {@link #submit(int, Object, Object, TickEffect)}, with the same
     * duplicate and vanish rules, except that the effect is queued for the play step only once its tick is confirmed ({@link Simulation#confirm}),
     * in submission order, so that an effect that a run again of its tick no longer submits never plays. An effect of a confirmed tick or of a
     * setup tick is queued at once. A driver that confirms each tick after it ran plays it at the next play step.
     *
     * @param tick   the tick of the effect, {@link #SETUP_TICK} for an effect of a setup tick
     * @param source the source of the effect, compared by {@link Object#equals}
     * @param kind   the kind of the effect, compared by {@link Object#equals}
     * @param effect the effect
     * @return {@code true} if the effect was queued or waits for the confirmation of its tick, {@code false} if it was skipped or its tick is not
     *         presented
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
     * Marks the kept effect of a key current again when a run again of its tick submits it, and counts the skip.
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
     * Moves the first waiting effect that a submit of a later tick matches to that tick and keeps it as an effect of the tick.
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
            this.movedCount++;

            return true;
        }

        return false;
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
     * Drops the effects queued for the next play step that did not play yet, and the confirmed-only effects that wait for the confirmation of
     * their tick, for a client that skips the effects submitted so far, such as those of setup ticks it does not present: they never play, and
     * while a restore may still reach their tick the journal keeps only their keys, as effects of a tick that was not presented. The cancels of
     * played effects stay queued.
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
     * Marks the effects of the ticks from a tick on, which run again after a rollback: an effect that their new run submits again is a
     * duplicate, one that it does not submit vanishes at the end of its tick.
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
     * those that played in the order they were submitted and takes those that did not play yet off the queue; a confirmed-only effect that
     * waits for its tick's confirmation never plays. Those submitted while the journal did not present, and those dropped unplayed
     * ({@link #dropQueued}), are forgotten without a cancel. A vanished effect with a match window waits instead, until a submit takes it over
     * or the re-simulation reached both the frontier and the end of its window: once a run of the tick before the frontier or a later one ends,
     * the waiting effects whose window ends at that tick or before vanish as above, and the frontier follows the tick.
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

            if (entry.matchWindow > 0) {
                this.waiting.add(entry);
            } else {
                this.vanish(entry);
            }
        }

        if (tick + 1 >= this.frontierTick) {
            this.resolveWaiting(tick);

            this.frontierTick = tick + 1;
        }
    }

    /**
     * Confirms the ticks below a count: no rollback reaches them any more, so their effects are final and forgotten; those that did not play
     * yet still play at the next play step, and the confirmed-only effects of the confirmed ticks are queued for it, in tick order and in
     * submission order within a tick. The vanished effects that wait keep waiting.
     *
     * @param ticks the ticks confirmed so far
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
     * Drops the course after a tick, along which the game goes on no more: the vanished effects that wait vanish now, and the tick
     * becomes the frontier.
     *
     * @param tick the game's tick, the first tick of the new course
     */
    void dropCourse(int tick) {
        for (Entry entry : this.waiting) {
            this.vanish(entry);
        }

        this.waiting.clear();

        this.frontierTick = tick;
    }

    /**
     * Lets every waiting effect whose match window ends at a tick or before vanish, in the order they started to wait; the others keep waiting.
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
     * Lets an effect that a run again no longer has vanish: queues the cancel of a played effect, takes an unplayed one off the queue and counts
     * it dropped, and forgets an effect of a tick that was not presented without either.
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
