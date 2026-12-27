package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Keeps the effects of the ticks that a {@link Simulation} may run again and plays them outside the ticks ({@link #play}). An effect has a
 * key: its tick, its source and its kind. The {@link Simulation} that owns the journal drives it:
 * <ul>
 *     <li>an effect submitted for the first time plays at the next play step, also before its tick is confirmed;</li>
 *     <li>after a restore ({@link Simulation#restore}), an effect submitted again with the same key is a duplicate and is skipped;</li>
 *     <li>an effect that a run again of its tick does not submit vanishes: a played effect is cancelled at the next play step
 *     ({@link TickEffect#cancel}), before the effects the run newly submitted for the tick, an unplayed one never plays;</li>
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
 * keys while a restore may reach their tick. {@link #dropQueued} drops the queued effects that did not play. An effect queued with
 * {@link #queue} belongs to no tick: it plays at the next play step, also while the journal does not present, and {@link #dropQueued} keeps it.
 * <p>
 * The journal tells each effect it received once when it no longer holds it ({@link TickEffect#release()}). It reuses its entries and indexes
 * the kept effects by tick and key, so a journal whose ticks hold no more effects than before allocates nothing.
 * <p>
 * The journal is not thread-safe.
 */
public final class TickEffects {
    /**
     * The tick of the effects of a setup tick ({@link Simulation#setupTick}), below every tick.
     */
    public static final int SETUP_TICK = -1;

    /**
     * The odd multiplier that combines the hash codes of a key.
     */
    private static final int HASH_MULTIPLIER = 31;
    /**
     * The entries a new bucket holds before it grows.
     */
    private static final int INITIAL_BUCKET_CAPACITY = 8;
    /**
     * The buckets a journal holds before its bucket array grows.
     */
    private static final int INITIAL_BUCKET_COUNT = 16;

    /**
     * Holds one submitted effect with its key and where the journal holds it. The journal reuses its entries.
     */
    private static final class Entry {
        private int tick;
        private @Nullable Object source;
        private @Nullable Object kind;
        private int hash;

        private boolean confirmedOnly;
        private boolean untracked;

        private @Nullable TickEffect effect;
        private boolean presented;
        private int matchWindow;

        private boolean current;
        private boolean played;

        private boolean kept;
        private boolean waiting;
        private boolean queued;

        private Entry() {
            this.tick   = 0;
            this.source = null;
            this.kind   = null;
            this.hash   = 0;

            this.confirmedOnly = false;
            this.untracked     = false;

            this.effect      = null;
            this.presented   = false;
            this.matchWindow = 0;

            this.current = false;
            this.played  = false;

            this.kept    = false;
            this.waiting = false;
            this.queued  = false;
        }

        /**
         * Sets the key and the effect of a fresh entry that the journal does not hold yet.
         */
        private void set(int tick, @Nullable Object source, @Nullable Object kind, int hash,
                         boolean confirmedOnly, boolean untracked,
                         @NotNull TickEffect effect, boolean presented, int matchWindow) {
            this.tick   = tick;
            this.source = source;
            this.kind   = kind;
            this.hash   = hash;

            this.confirmedOnly = confirmedOnly;
            this.untracked     = untracked;

            this.effect      = effect;
            this.presented   = presented;
            this.matchWindow = matchWindow;

            this.current = true;
            this.played  = false;
        }

        private boolean hasKey(int hash, @NotNull Object source, @NotNull Object kind) {
            return this.hash == hash && Objects.equals(this.source, source) && Objects.equals(this.kind, kind);
        }

        /**
         * Tests whether a submit of a later tick takes this vanished effect over: the same source, kind and presenting state, at a tick within
         * the match window after the effect's own.
         */
        private boolean isMatchedBy(int tick, int hash, @NotNull Object source, @NotNull Object kind, boolean presenting) {
            return tick > this.tick &&
                   tick - this.tick <= this.matchWindow &&
                   this.presented == presenting &&
                   this.hasKey(hash, source, kind);
        }

        /**
         * @return {@code true} if the journal keeps, waits on or queues the entry, {@code false} otherwise
         */
        private boolean isHeld() {
            return this.kept || this.waiting || this.queued;
        }
    }

    /**
     * Holds the kept entries of one tick in submit order with an open addressing index of their keys. The journal reuses its buckets.
     */
    private static final class Bucket {
        private int tick;

        private @Nullable Entry @NotNull [] entries;
        private int count;
        private int @NotNull [] slots;

        private Bucket() {
            this.tick = 0;

            this.entries = new Entry[INITIAL_BUCKET_CAPACITY];
            this.count   = 0;
            this.slots   = new int[INITIAL_BUCKET_CAPACITY * 2];
        }

        /**
         * Spreads the high bits of a key hash into the low bits that select a slot.
         */
        private static int spread(int hash) {
            return hash ^ (hash >>> Short.SIZE);
        }

        private @NotNull Entry getEntry(int position) {
            return Objects.requireNonNull(this.entries[position]);
        }

        /**
         * Finds the entry of a key.
         */
        private @Nullable Entry find(int hash, @NotNull Object source, @NotNull Object kind) {
            int mask = this.slots.length - 1;
            int slot = spread(hash) & mask;

            while (this.slots[slot] != 0) {
                Entry entry = this.getEntry(this.slots[slot] - 1);

                if (entry.hasKey(hash, source, kind)) {
                    return entry;
                }

                slot = (slot + 1) & mask;
            }

            return null;
        }

        /**
         * Appends an entry after the entries of the tick and indexes its key.
         */
        private void add(@NotNull Entry entry) {
            int position = this.count;

            if (position == this.entries.length) {
                this.entries = Arrays.copyOf(this.entries, position * 2);
                this.slots   = new int[this.entries.length * 2];

                this.entries[position] = entry;
                this.count++;
                this.reindex();

                return;
            }

            this.entries[position] = entry;
            this.count++;
            this.index(position);
        }

        /**
         * Indexes the keys of every entry again, after entries left the bucket.
         */
        private void reindex() {
            Arrays.fill(this.slots, 0);

            for (int position = 0; position < this.count; position++) {
                this.index(position);
            }
        }

        private void index(int position) {
            int mask = this.slots.length - 1;
            int slot = spread(this.getEntry(position).hash) & mask;

            while (this.slots[slot] != 0) {
                slot = (slot + 1) & mask;
            }

            this.slots[slot] = position + 1;
        }

        /**
         * Empties the bucket for reuse.
         */
        private void clear() {
            Arrays.fill(this.entries, 0, this.count, null);
            Arrays.fill(this.slots, 0);

            this.count = 0;
        }
    }

    /**
     * Combines the hash codes of a key's source and kind.
     */
    private static int hash(@NotNull Object source, @NotNull Object kind) {
        return HASH_MULTIPLIER * source.hashCode() + kind.hashCode();
    }


    private @Nullable Bucket @NotNull [] buckets;
    private int bucketCount;
    private int keptCount;
    private final @NotNull List<@NotNull Entry> waiting;
    private final @NotNull ArrayDeque<@NotNull Entry> queue;

    private int freshTick;
    private int freshCount;
    private int vanishedCount;
    private final @NotNull List<@NotNull Entry> reordered;

    private final @NotNull ArrayDeque<@NotNull Entry> freeEntries;
    private final @NotNull ArrayDeque<@NotNull Bucket> freeBuckets;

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
        this.buckets     = new Bucket[INITIAL_BUCKET_COUNT];
        this.bucketCount = 0;
        this.keptCount   = 0;
        this.waiting     = new ArrayList<>();
        this.queue       = new ArrayDeque<>();

        this.freshTick     = SETUP_TICK;
        this.freshCount    = 0;
        this.vanishedCount = 0;
        this.reordered     = new ArrayList<>();

        this.freeEntries = new ArrayDeque<>();
        this.freeBuckets = new ArrayDeque<>();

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
        return this.keptCount;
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
     * <p>
     * The key's source and kind keep their hash code and equality while the journal holds the effect.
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

        int hash = hash(source, kind);
        boolean kept = tick >= this.confirmedTicks;

        if (kept && (this.skipDuplicate(tick, hash, source, kind) || this.takeOver(tick, hash, source, kind, matchWindow))) {
            effect.release();

            return false;
        }

        if (!this.presenting) {
            if (kept) {
                this.keep(this.obtainEntry(tick, source, kind, hash, false, false, effect, false, matchWindow));
            } else {
                effect.release();
            }

            return false;
        }

        Entry submitted = this.obtainEntry(tick, source, kind, hash, false, false, effect, true, matchWindow);

        if (kept) {
            this.keep(submitted);
        }

        if (this.freshTick != tick) {
            this.freshTick  = tick;
            this.freshCount = 0;
        }

        this.enqueue(submitted);
        this.freshCount++;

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
        int hash = hash(source, kind);
        boolean kept = tick >= this.confirmedTicks;

        if (kept && this.skipDuplicate(tick, hash, source, kind)) {
            effect.release();

            return false;
        }

        if (!this.presenting) {
            if (kept) {
                this.keep(this.obtainEntry(tick, source, kind, hash, true, false, effect, false, 0));
            } else {
                effect.release();
            }

            return false;
        }

        Entry submitted = this.obtainEntry(tick, source, kind, hash, kept, false, effect, true, 0);

        if (kept) {
            this.keep(submitted);
        } else {
            this.enqueue(submitted);
        }

        return true;
    }

    /**
     * Queues an effect that belongs to no tick for the next play step, also while the journal does not present. No restore or confirm reaches
     * it, and {@link #dropQueued} keeps it.
     *
     * @param effect the effect
     */
    public void queue(@NotNull TickEffect effect) {
        this.enqueue(this.obtainEntry(SETUP_TICK, null, null, 0, false, true, effect, true, 0));
    }

    /**
     * Marks the kept effect of a key current again and counts the skip.
     */
    private boolean skipDuplicate(int tick, int hash, @NotNull Object source, @NotNull Object kind) {
        Bucket bucket = this.findBucket(tick);
        Entry entry = bucket != null ? bucket.find(hash, source, kind) : null;

        if (entry == null) {
            return false;
        }

        entry.current = true;
        this.skippedCount++;

        return true;
    }

    /**
     * Moves the first waiting effect that the submit matches to the submit's tick.
     */
    private boolean takeOver(int tick, int hash, @NotNull Object source, @NotNull Object kind, int matchWindow) {
        for (int index = 0; index < this.waiting.size(); index++) {
            Entry entry = this.waiting.get(index);

            if (!entry.isMatchedBy(tick, hash, source, kind, this.presenting)) {
                continue;
            }

            this.waiting.remove(index);

            entry.waiting     = false;
            entry.tick        = tick;
            entry.matchWindow = matchWindow;
            entry.current     = true;

            this.keep(entry);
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
            TickEffect effect = Objects.requireNonNull(entry.effect);

            entry.queued = false;

            if (entry.played) {
                this.cancelledCount++;

                try {
                    effect.cancel();
                } finally {
                    this.releaseIfDone(entry);
                }

                continue;
            }

            entry.played = true;
            this.playedCount++;
            played++;

            try {
                effect.play();
            } finally {
                this.releaseIfDone(entry);
            }
        }

        return played;
    }

    /**
     * Drops the queued effects that did not play and the confirmed-only effects that wait for their tick's confirmation. The journal keeps
     * their keys as effects of ticks that were not presented. Queued cancels and the effects of no tick ({@link #queue}) stay.
     *
     * @return the number of effects dropped
     */
    public int dropQueued() {
        int dropped = 0;
        int queuedCount = this.queue.size();

        for (int index = 0; index < queuedCount; index++) {
            Entry entry = this.queue.removeFirst();

            if (entry.played || entry.untracked) {
                this.queue.addLast(entry);

                continue;
            }

            entry.queued    = false;
            entry.presented = false;
            dropped++;

            this.releaseIfDone(entry);
        }

        for (int position = 0; position < this.bucketCount; position++) {
            Bucket bucket = this.getBucket(position);

            for (int index = 0; index < bucket.count; index++) {
                Entry entry = bucket.getEntry(index);

                if (entry.confirmedOnly && entry.presented && !entry.played) {
                    entry.presented = false;
                    dropped++;
                }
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
        int found = this.findBucketPosition(tick);

        for (int position = found >= 0 ? found : -found - 1; position < this.bucketCount; position++) {
            Bucket bucket = this.getBucket(position);

            for (int index = 0; index < bucket.count; index++) {
                bucket.getEntry(index).current = false;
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
        int position = this.findBucketPosition(tick);

        this.vanishedCount = 0;

        if (position >= 0) {
            this.endBucket(position);
        }

        if (this.freshTick == tick) {
            this.moveVanishedBeforeFresh();
        }

        this.freshCount = 0;

        if (tick + 1 >= frontierTick) {
            this.resolveWaiting(tick);
        }
    }

    /**
     * Takes the entries of a bucket that are not current out of it, in submit order: those with a match window wait, the others vanish.
     */
    private void endBucket(int position) {
        Bucket bucket = this.getBucket(position);
        int count = bucket.count;
        int current = 0;

        for (int index = 0; index < count; index++) {
            Entry entry = bucket.getEntry(index);

            if (entry.current) {
                bucket.entries[current] = entry;
                current++;

                continue;
            }

            entry.kept = false;
            this.keptCount--;

            if (entry.matchWindow > 0) {
                entry.waiting = true;

                this.waiting.add(entry);
            } else {
                this.vanish(entry);
            }

            this.releaseIfDone(entry);
        }

        if (current == count) {
            return;
        }

        Arrays.fill(bucket.entries, current, count, null);
        bucket.count = current;

        if (current == 0) {
            this.removeBucket(position);
        } else {
            bucket.reindex();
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

        int confirmed = 0;

        while (confirmed < this.bucketCount && this.getBucket(confirmed).tick < ticks) {
            Bucket bucket = this.getBucket(confirmed);

            for (int index = 0; index < bucket.count; index++) {
                Entry entry = bucket.getEntry(index);

                entry.kept = false;
                this.keptCount--;

                if (entry.confirmedOnly && entry.presented && !entry.played) {
                    this.enqueue(entry);
                }

                this.releaseIfDone(entry);
            }

            bucket.clear();
            this.freeBuckets.addLast(bucket);
            confirmed++;
        }

        if (confirmed == 0) {
            return;
        }

        System.arraycopy(this.buckets, confirmed, this.buckets, 0, this.bucketCount - confirmed);
        Arrays.fill(this.buckets, this.bucketCount - confirmed, this.bucketCount, null);

        this.bucketCount -= confirmed;
    }

    /**
     * Drops the course after the game's tick: the waiting effects vanish.
     */
    void dropCourse() {
        for (int index = 0; index < this.waiting.size(); index++) {
            Entry entry = this.waiting.get(index);

            entry.waiting = false;

            this.vanish(entry);
            this.releaseIfDone(entry);
        }

        this.waiting.clear();
    }

    /**
     * Lets every waiting effect whose match window ends at a tick or before vanish, in waiting order.
     */
    private void resolveWaiting(int tick) {
        int index = 0;

        while (index < this.waiting.size()) {
            Entry entry = this.waiting.get(index);

            if (entry.tick + entry.matchWindow > tick) {
                index++;

                continue;
            }

            this.waiting.remove(index);
            entry.waiting = false;

            this.vanish(entry);
            this.releaseIfDone(entry);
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
            this.enqueue(entry);
            this.vanishedCount++;

            return;
        }

        if (entry.queued) {
            this.queue.remove(entry);
            entry.queued = false;
        }

        this.droppedCount++;
    }

    /**
     * Moves the cancels that the end of a tick queued ahead of the effects that the run newly submitted for the tick, which end the queue.
     */
    private void moveVanishedBeforeFresh() {
        ArrayDeque<Entry> queued = this.queue;
        List<Entry> moved = this.reordered;
        int vanished = this.vanishedCount;
        int fresh = Math.min(this.freshCount, queued.size() - vanished);

        if (vanished == 0 || fresh <= 0) {
            return;
        }

        for (int index = 0; index < vanished + fresh; index++) {
            moved.add(queued.removeLast());
        }

        for (int index = vanished - 1; index >= 0; index--) {
            queued.addLast(moved.get(index));
        }

        for (int index = vanished + fresh - 1; index >= vanished; index--) {
            queued.addLast(moved.get(index));
        }

        moved.clear();
    }

    private void enqueue(@NotNull Entry entry) {
        this.queue.addLast(entry);
        entry.queued = true;
    }

    /**
     * Takes a reused entry and sets its key and effect.
     */
    private @NotNull Entry obtainEntry(int tick, @Nullable Object source, @Nullable Object kind, int hash,
                                       boolean confirmedOnly, boolean untracked,
                                       @NotNull TickEffect effect, boolean presented, int matchWindow) {
        Entry entry = this.freeEntries.pollFirst();

        if (entry == null) {
            entry = new Entry();
        }

        entry.set(tick, source, kind, hash, confirmedOnly, untracked, effect, presented, matchWindow);

        return entry;
    }

    /**
     * Returns an entry that the journal no longer keeps, waits on or queues to the reused entries and releases its effect.
     */
    private void releaseIfDone(@NotNull Entry entry) {
        if (entry.isHeld()) {
            return;
        }

        TickEffect effect = entry.effect;

        entry.source = null;
        entry.kind   = null;
        entry.effect = null;

        this.freeEntries.addLast(entry);

        if (effect != null) {
            effect.release();
        }
    }

    /**
     * Adds an entry to the bucket of its tick.
     */
    private void keep(@NotNull Entry entry) {
        this.requireBucket(entry.tick).add(entry);

        entry.kept = true;
        this.keptCount++;
    }

    private @NotNull Bucket getBucket(int position) {
        return Objects.requireNonNull(this.buckets[position]);
    }

    private @Nullable Bucket findBucket(int tick) {
        int position = this.findBucketPosition(tick);

        return position >= 0 ? this.getBucket(position) : null;
    }

    /**
     * Searches the buckets, ordered by tick, for the bucket of a tick.
     *
     * @return the position of the bucket, or {@code -(insertion position) - 1} if the tick has none
     */
    private int findBucketPosition(int tick) {
        int low = 0;
        int high = this.bucketCount - 1;

        while (low <= high) {
            int middle = (low + high) >>> 1;
            int middleTick = this.getBucket(middle).tick;

            if (middleTick < tick) {
                low = middle + 1;
            } else if (middleTick > tick) {
                high = middle - 1;
            } else {
                return middle;
            }
        }

        return -low - 1;
    }

    /**
     * Returns the bucket of a tick, inserted in tick order from the reused buckets if the tick has none.
     */
    private @NotNull Bucket requireBucket(int tick) {
        int count = this.bucketCount;

        if (count > 0 && this.getBucket(count - 1).tick == tick) {
            return this.getBucket(count - 1);
        }

        int position = this.findBucketPosition(tick);

        if (position >= 0) {
            return this.getBucket(position);
        }

        int insertion = -position - 1;
        Bucket bucket = this.freeBuckets.pollFirst();

        if (bucket == null) {
            bucket = new Bucket();
        }

        if (count == this.buckets.length) {
            this.buckets = Arrays.copyOf(this.buckets, count * 2);
        }

        System.arraycopy(this.buckets, insertion, this.buckets, insertion + 1, count - insertion);

        bucket.tick = tick;

        this.buckets[insertion] = bucket;
        this.bucketCount++;

        return bucket;
    }

    /**
     * Takes an empty bucket out of the bucket order and keeps it for reuse.
     */
    private void removeBucket(int position) {
        Bucket bucket = this.getBucket(position);

        System.arraycopy(this.buckets, position + 1, this.buckets, position, this.bucketCount - position - 1);

        this.bucketCount--;
        this.buckets[this.bucketCount] = null;

        bucket.clear();
        this.freeBuckets.addLast(bucket);
    }
}
