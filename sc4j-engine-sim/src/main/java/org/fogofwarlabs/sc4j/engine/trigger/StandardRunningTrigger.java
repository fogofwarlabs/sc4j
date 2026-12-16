package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the execution state of one trigger for one player in its own fields: the engine default {@link RunningTrigger}. Its wait belongs to it
 * alone ({@link #getWait()}).
 */
public final class StandardRunningTrigger implements RunningTrigger, StateHashContributor, SnapshotContributor {
    /**
     * Holds the wait of the running trigger in the running trigger's fields.
     */
    private final class OwnWait implements TriggerWait {
        /**
         * @return {@code true} if the wait runs, {@code false} otherwise
         */
        @Override
        public boolean isRunning() {
            return StandardRunningTrigger.this.waitRemaining > 0;
        }

        /**
         * @return the remaining time in the wait unit, {@code 0} if the wait does not run, {@link #WITHOUT_EXPIRY} for a wait without expiry
         */
        @Override
        public int getRemaining() {
            return StandardRunningTrigger.this.waitRemaining;
        }

        /**
         * Starts the wait for a time.
         *
         * @param time the time in the wait unit; {@code 0} or less starts no wait, {@link #WITHOUT_EXPIRY} waits until {@link #end()}
         */
        @Override
        public void start(int time) {
            StandardRunningTrigger.this.waitRemaining = Math.max(0, time);
        }

        /**
         * Ends the wait.
         */
        @Override
        public void end() {
            StandardRunningTrigger.this.waitRemaining = 0;
        }


        /**
         * Counts the wait down by a time, to {@code 0} at the least. A wait that does not run and a wait of {@link #WITHOUT_EXPIRY} stay as they
         * are.
         *
         * @param time the time that passed, in the wait unit
         */
        @Override
        public void countDown(int time) {
            int remaining = StandardRunningTrigger.this.waitRemaining;

            if (remaining != WITHOUT_EXPIRY) {
                StandardRunningTrigger.this.waitRemaining = Math.max(0, remaining - time);
            }
        }
    }


    private final @NotNull Trigger trigger;
    private final @NotNull Player player;
    private final @NotNull TriggerWait wait;

    private boolean runningActions;
    private int actionIndex;

    private int waitRemaining;
    private boolean waiting;

    private boolean repeating;
    private boolean done;

    /**
     * Creates a {@link StandardRunningTrigger} instance that has not run.
     *
     * @param trigger the trigger
     * @param player  the player it runs for
     */
    public StandardRunningTrigger(@NotNull Trigger trigger, @NotNull Player player) {
        this.trigger = trigger;
        this.player  = player;
        this.wait    = new OwnWait();

        this.runningActions = false;
        this.actionIndex    = 0;

        this.waitRemaining = 0;
        this.waiting       = false;

        this.repeating = trigger.isRepeating();
        this.done      = false;
    }

    /**
     * @return the trigger
     */
    @Override
    public @NotNull Trigger getTrigger() {
        return this.trigger;
    }

    /**
     * @return the player the trigger runs for
     */
    @Override
    public @NotNull Player getPlayer() {
        return this.player;
    }

    /**
     * @return {@code true} if the actions run and the next run resumes at the action index, {@code false} if the next run tests the conditions
     */
    @Override
    public boolean isRunningActions() {
        return this.runningActions;
    }

    /**
     * Sets whether the conditions of the trigger held and its actions run until the last one finished.
     *
     * @param runningActions whether the actions run
     */
    @Override
    public void setRunningActions(boolean runningActions) {
        this.runningActions = runningActions;
    }

    /**
     * @return the index of the action the next run resumes at, {@code 0} while the actions do not run
     */
    @Override
    public int getActionIndex() {
        return this.actionIndex;
    }

    /**
     * Sets the index of the action the next run resumes at.
     *
     * @param actionIndex the action index, {@code 0} while the actions do not run
     */
    @Override
    public void setActionIndex(int actionIndex) {
        this.actionIndex = actionIndex;
    }

    /**
     * @return {@code true} if a wait action of the trigger started a wait and waits for it to end, {@code false} otherwise
     */
    @Override
    public boolean isWaiting() {
        return this.waiting;
    }

    /**
     * Sets whether a wait action of the trigger started a wait and waits for it to end.
     *
     * @param waiting whether the wait action waits
     */
    @Override
    public void setWaiting(boolean waiting) {
        this.waiting = waiting;
    }

    /**
     * Returns the wait the wait actions of the trigger start and wait for: the trigger's own or one shared by a wider owner. The same wait is
     * returned on every call.
     * <p>
     * Returns the trigger's own wait.
     *
     * @return the wait
     */
    @Override
    public @NotNull TriggerWait getWait() {
        return this.wait;
    }

    /**
     * @return {@code true} if the trigger runs again each time its conditions hold, {@code false} if it is done after one run
     */
    @Override
    public boolean isRepeating() {
        return this.repeating;
    }

    /**
     * Sets whether the trigger runs again each time its conditions hold.
     *
     * @param repeating whether the trigger repeats
     */
    @Override
    public void setRepeating(boolean repeating) {
        this.repeating = repeating;
    }

    /**
     * @return {@code true} if the trigger ran and does not repeat, {@code false} otherwise
     */
    @Override
    public boolean isDone() {
        return this.done;
    }

    /**
     * Sets whether the trigger is done.
     *
     * @param done whether the trigger is done
     */
    @Override
    public void setDone(boolean done) {
        this.done = done;
    }


    /**
     * Mixes this part of the simulation state into the hash: the running actions flag, the action index, the remaining wait, the waiting,
     * repeating and done flags.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixBoolean(this.runningActions);
        hash.mix(this.actionIndex);
        hash.mix(this.waitRemaining);
        hash.mixBoolean(this.waiting);
        hash.mixBoolean(this.repeating);
        hash.mixBoolean(this.done);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the running actions flag, the action index, the remaining wait, the waiting, repeating and done
     * flags.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBoolean(this.runningActions);
        writer.writeInt(this.actionIndex);
        writer.writeInt(this.waitRemaining);
        writer.writeBoolean(this.waiting);
        writer.writeBoolean(this.repeating);
        writer.writeBoolean(this.done);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.runningActions = reader.readBoolean();
        this.actionIndex    = reader.readInt();

        this.waitRemaining = reader.readInt();
        this.waiting       = reader.readBoolean();

        this.repeating = reader.readBoolean();
        this.done      = reader.readBoolean();
    }
}
