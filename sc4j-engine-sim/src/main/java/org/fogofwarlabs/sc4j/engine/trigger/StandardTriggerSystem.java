package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.trigger.action.WaitAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the {@link Trigger}s of a game: the engine default {@link TriggerSystem}. A mod registers it under {@link TriggerSystem#KEY} and lists it
 * as a tick phase.
 * {@snippet :
 * builder.useSystem(TriggerSystem.KEY, context -> new StandardTriggerSystem.Builder().addTriggers(StandardTriggerUtils.createAnnihilation()).build())
 *        .addTickPhase(TriggerSystem.KEY);
 *}
 * <p>
 * The attach creates one {@link RunningTrigger} per trigger and player it runs for: in ascending player slot order, the triggers of a slot in
 * definition order. A trigger for all players runs for every setup slot a person or a computer plays ({@link ControllerKind#isPlaying()}).
 * <p>
 * The phase runs at the interval ({@link #getSchedule()}). It counts the {@link TriggerTimers} down by the interval and every distinct wait
 * once by {@link TriggerContext#getWaitCountdown()}, then runs each running trigger that is not done and whose player is
 * {@link PlayerOutcome#PLAYING} in the {@link GameOutcome}. A trigger whose actions do not run tests its conditions in list order and starts
 * its actions once all hold. The actions run in list order from the resume index up to the first that does not finish. A trigger whose
 * actions all finished starts over if it repeats and is done otherwise. Records and execution state are read on every run.
 * <p>
 * The context provides the timers, the regions and the messages, each announced as a {@link TriggerMessageSentEvent}.
 * <p>
 * Determinism contract: the phase walks the running triggers in the order above, draws no random value itself and allocates nothing. The
 * timers, the regions and the running triggers in run order are mixed into the state hash when they are a {@link StateHashContributor} and
 * snapshotted when they are a {@link SnapshotContributor}; otherwise the game's simulation state covers them. One that cannot snapshot or
 * that hashes state without a snapshot makes the system unable to snapshot.
 */
public class StandardTriggerSystem implements TriggerSystem, StateHashContributor, SnapshotContributor, TickPhase {
    /**
     * The number of timers unless the builder sets another.
     */
    public static final int DEFAULT_TIMER_COUNT = 8;

    /**
     * Builds {@link StandardTriggerSystem} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull Trigger> triggers;

        private int interval;
        private @NotNull TriggerWaitUnit waitUnit;

        private int timerCount;
        private @Nullable TriggerTimers timers;
        private @NotNull List<@NotNull WorldRegion> movableRegions;
        private @Nullable TriggerRegions regions;
        private @NotNull RunningTriggerFactory runningTriggerFactory;

        /**
         * Creates a {@link Builder} instance without triggers that runs every tick with {@value #DEFAULT_TIMER_COUNT} timers
         * ({@link StandardTriggerTimers}), regions that move none ({@link StandardTriggerRegions}), waits in ticks ({@link TriggerWaitUnit#TICKS})
         * and {@link StandardRunningTrigger}s.
         */
        public Builder() {
            this.triggers = new ArrayList<>();

            this.interval = 1;
            this.waitUnit = TriggerWaitUnit.TICKS;

            this.timerCount            = DEFAULT_TIMER_COUNT;
            this.timers                = null;
            this.movableRegions        = List.of();
            this.regions               = null;
            this.runningTriggerFactory = (trigger, triggerIndex, player) -> new StandardRunningTrigger(trigger, player);
        }

        /**
         * Appends a trigger.
         *
         * @param trigger the trigger
         * @return this instance for chaining
         */
        public @NotNull Builder addTrigger(@NotNull Trigger trigger) {
            this.triggers.add(trigger);

            return this;
        }

        /**
         * Appends triggers in list order.
         *
         * @param triggers the triggers
         * @return this instance for chaining
         */
        public @NotNull Builder addTriggers(@NotNull List<@NotNull Trigger> triggers) {
            this.triggers.addAll(triggers);

            return this;
        }

        /**
         * Sets the number of ticks between two runs of the triggers.
         *
         * @param interval the interval, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the interval is below {@code 1}
         */
        public @NotNull Builder setInterval(int interval) {
            if (interval < 1) {
                throw Exceptions.newIllegalArgumentException("The trigger interval {0} is below 1.", interval);
            }

            this.interval = interval;

            return this;
        }

        /**
         * Sets the number of engine default timers the conditions and actions read and set ({@link StandardTriggerTimers}).
         *
         * @param timerCount the number of timers, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the count is negative
         */
        public @NotNull Builder setTimerCount(int timerCount) {
            if (timerCount < 0) {
                throw Exceptions.newIllegalArgumentException("Invalid trigger timer count: {0}", timerCount);
            }

            this.timerCount = timerCount;

            return this;
        }

        /**
         * Sets the timers of the one game this builder builds a system for, in place of the engine default timers. The system hashes and snapshots
         * them only when they are a {@link StateHashContributor} or a {@link SnapshotContributor}.
         *
         * @param timers the timers of the game
         * @return this instance for chaining
         */
        public @NotNull Builder setTimers(@NotNull TriggerTimers timers) {
            this.timers = timers;

            return this;
        }

        /**
         * Sets the regions that the engine default regions of every built system move ({@link StandardTriggerRegions}); the other regions never move.
         *
         * @param movableRegions the regions, in a fixed order, each once
         * @return this instance for chaining
         */
        public @NotNull Builder setMovableRegions(@NotNull List<? extends @NotNull WorldRegion> movableRegions) {
            this.movableRegions = List.copyOf(movableRegions);

            return this;
        }

        /**
         * Sets the regions of the one game this builder builds a system for, in place of the engine default regions. The system hashes and snapshots
         * them only when they are a {@link StateHashContributor} or a {@link SnapshotContributor}.
         *
         * @param regions the regions of the game
         * @return this instance for chaining
         */
        public @NotNull Builder setRegions(@NotNull TriggerRegions regions) {
            this.regions = regions;

            return this;
        }

        /**
         * Sets the wait unit of the triggers. The waits count down by the interval converted to this unit
         * ({@link TriggerContext#getWaitCountdown()}).
         *
         * @param waitUnit converts the ticks of the interval into the time of an update
         * @return this instance for chaining
         */
        public @NotNull Builder setWaitUnit(@NotNull TriggerWaitUnit waitUnit) {
            this.waitUnit = waitUnit;

            return this;
        }

        /**
         * Sets how the system of the one game this builder builds a system for creates its running triggers, in place of
         * {@link StandardRunningTrigger}s. The system hashes and snapshots a running trigger only when it is a {@link StateHashContributor} or a
         * {@link SnapshotContributor}.
         *
         * @param runningTriggerFactory creates the running trigger of a trigger and a player when the system is attached
         * @return this instance for chaining
         */
        public @NotNull Builder setRunningTriggerFactory(@NotNull RunningTriggerFactory runningTriggerFactory) {
            this.runningTriggerFactory = runningTriggerFactory;

            return this;
        }

        /**
         * Builds a {@link StandardTriggerSystem} instance with these triggers and settings.
         *
         * @return the built {@link StandardTriggerSystem} instance
         */
        public @NotNull StandardTriggerSystem build() {
            return new StandardTriggerSystem(this);
        }
    }

    /**
     * Carries the game, the current player, the wait countdown, the timers, the regions and the message channel to the conditions and actions,
     * and is the messages service.
     */
    private static final class Context implements TriggerContext, TriggerMessages {
        private final @NotNull Game game;
        private final int interval;
        private final @NotNull TriggerWaitUnit waitUnit;

        private final @NotNull TriggerTimers timers;
        private final @NotNull TriggerRegions regions;
        private final @NotNull EventChannel<TriggerMessageSentEvent> messages;

        private @Nullable Player currentPlayer;

        private final @NotNull MutableOrderTarget scratchTarget;

        private Context(@NotNull Game game, int interval, @NotNull TriggerWaitUnit waitUnit, @NotNull TriggerTimers timers,
                        @NotNull TriggerRegions regions, @NotNull EventChannel<TriggerMessageSentEvent> messages) {
            this.game     = game;
            this.interval = interval;
            this.waitUnit = waitUnit;

            this.timers   = timers;
            this.regions  = regions;
            this.messages = messages;

            this.currentPlayer = null;

            this.scratchTarget = new MutableOrderTarget();
        }

        /**
         * @return the game whose triggers run
         */
        @Override
        public @NotNull Game getGame() {
            return this.game;
        }

        /**
         * @return the player whose triggers run, or {@code null} outside the triggers of a player
         */
        @Override
        public @Nullable Player findCurrentPlayer() {
            return this.currentPlayer;
        }

        private void setCurrentPlayer(@Nullable Player currentPlayer) {
            this.currentPlayer = currentPlayer;
        }

        /**
         * Returns the time by which the trigger system counts every {@link TriggerWait} down in the running update, in the wait unit of the
         * triggers ({@link WaitAction}). The value may change from one update to the next.
         * <p>
         * Returns the interval converted to the wait unit ({@link Builder#setWaitUnit}) at every call.
         *
         * @return the time of the update, in the wait unit
         */
        @Override
        public int getWaitCountdown() {
            return this.waitUnit.convertTicks(this.game, this.interval);
        }

        /**
         * Returns a target the actions fill for an order.
         * <p>
         * Returns the target of this context.
         *
         * @return a reusable target; the order system copies it
         */
        @Override
        public @NotNull MutableOrderTarget getScratchTarget() {
            return this.scratchTarget;
        }


        /**
         * Finds the timers of the trigger system.
         * <p>
         * Returns the timers of the system.
         *
         * @return the timers
         */
        @Override
        public @NotNull TriggerTimers findTimers() {
            return this.timers;
        }

        /**
         * Finds the regions service of the trigger system.
         * <p>
         * Returns the regions of the system.
         *
         * @return the regions
         */
        @Override
        public @NotNull TriggerRegions findRegions() {
            return this.regions;
        }

        /**
         * Finds the messages service of the trigger system.
         * <p>
         * Returns this context, which announces the messages ({@link TriggerMessageSentEvent}).
         *
         * @return this context
         */
        @Override
        public @NotNull TriggerMessages findMessages() {
            return this;
        }

        /**
         * Displays a message of a trigger to a player.
         * <p>
         * Announces it as a {@link TriggerMessageSentEvent}.
         *
         * @param player the player the message is for
         * @param text   the text
         */
        @Override
        public void displayMessage(@NotNull Player player, @NotNull String text) {
            EventChannel<TriggerMessageSentEvent> channel = this.messages;

            if (channel.isListened()) {
                TriggerMessageSentEvent event = channel.prepare();

                event.set(player, text);
                channel.publish(event);
            }
        }
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard trigger system is not attached.");
        }

        return value;
    }


    private final @NotNull List<@NotNull Trigger> triggers;
    private final int interval;
    private final @NotNull TriggerWaitUnit waitUnit;

    private final @NotNull TriggerTimers timers;
    private final @NotNull TriggerRegions regions;
    private final @NotNull RunningTriggerFactory runningTriggerFactory;

    private @Nullable Context context;
    private @NotNull RunningTrigger @NotNull [] running;
    private @NotNull TriggerWait @NotNull [] waits;

    /**
     * Creates a {@link StandardTriggerSystem} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    protected StandardTriggerSystem(@NotNull Builder builder) {
        TriggerTimers builderTimers = builder.timers;
        TriggerRegions builderRegions = builder.regions;

        this.triggers = List.copyOf(builder.triggers);
        this.interval = builder.interval;
        this.waitUnit = builder.waitUnit;

        this.timers                = builderTimers != null ? builderTimers : new StandardTriggerTimers(builder.timerCount);
        this.regions               = builderRegions != null ? builderRegions : new StandardTriggerRegions(builder.movableRegions);
        this.runningTriggerFactory = builder.runningTriggerFactory;

        this.context = null;
        this.running = new RunningTrigger[0];
        this.waits   = new TriggerWait[0];
    }

    /**
     * @return the running ticks at the interval ({@link Builder#setInterval})
     */
    @Override
    public @NotNull PhaseSchedule getSchedule() {
        return PhaseSchedule.RUNNING.withPeriod(this.interval, 0);
    }

    /**
     * @return the timers the conditions and actions read and set
     */
    public @NotNull TriggerTimers getTimers() {
        return this.timers;
    }

    /**
     * @return the regions the conditions and actions read and move
     */
    public @NotNull TriggerRegions getRegions() {
        return this.regions;
    }

    /**
     * @return the running triggers in run order
     */
    public @NotNull List<@NotNull RunningTrigger> getRunningTriggers() {
        return List.of(this.running);
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Creates the context and the running triggers in run order, and collects each distinct wait once, in the order of its first running
     * trigger.
     * <p>
     * Registers this system as a part of the game's state under the name of its key.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        List<RunningTrigger> created = new ArrayList<>();
        List<TriggerWait> createdWaits = new ArrayList<>();

        this.context = new Context(game, this.interval, this.waitUnit, this.timers, this.regions,
                                   game.getEvents().getChannel(TriggerMessageSentEvent.TYPE));

        for (Player player : game.getPlayers()) {
            PlayerSlot slot = game.findSlot(player);

            if (slot == null || !slot.getControllerKind().isPlaying()) {
                continue;
            }

            for (int index = 0; index < this.triggers.size(); index++) {
                Trigger trigger = this.triggers.get(index);

                if (trigger.isForAllPlayers() || trigger.getPlayerSlots().contains(player.getIndex())) {
                    created.add(this.runningTriggerFactory.create(trigger, index, player));
                }
            }
        }

        for (RunningTrigger trigger : created) {
            TriggerWait wait = trigger.getWait();
            int taken = createdWaits.size() - 1;

            while (taken >= 0 && createdWaits.get(taken) != wait) {
                taken--;
            }

            if (taken < 0) {
                createdWaits.add(wait);
            }
        }

        this.running = created.toArray(new RunningTrigger[0]);
        this.waits   = createdWaits.toArray(new TriggerWait[0]);

        game.addStateContributor(TriggerSystem.KEY.getName(), this, StateScope.SHARED);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Counts the timers and waits down and runs the triggers.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        Context attachedContext = requireAttached(this.context);
        GameOutcome outcome = game.getOutcome();
        int waitCountdown = attachedContext.getWaitCountdown();

        this.timers.countDown(this.interval);

        for (TriggerWait wait : this.waits) {
            wait.countDown(waitCountdown);
        }

        for (RunningTrigger trigger : this.running) {
            if (trigger.isDone() || outcome.getOutcome(trigger.getPlayer()) != PlayerOutcome.PLAYING) {
                continue;
            }

            attachedContext.setCurrentPlayer(trigger.getPlayer());
            this.runTrigger(attachedContext, trigger);
        }

        attachedContext.setCurrentPlayer(null);
    }

    /**
     * Mixes this part of the simulation state into the hash: the timers, the regions and the running triggers in run order, each if it
     * contributes.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        if (this.timers instanceof StateHashContributor contributor) {
            contributor.contributeStateHash(hash, scope);
        }

        if (this.regions instanceof StateHashContributor contributor) {
            contributor.contributeStateHash(hash, scope);
        }

        for (RunningTrigger trigger : this.running) {
            if (trigger instanceof StateHashContributor contributor) {
                contributor.contributeStateHash(hash, scope);
            }
        }
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * Checks the timers, the regions and the running triggers that contribute to the state hash.
     *
     * @return {@code true} if this part holds state its shared pass leaves out, {@code false} otherwise
     */
    @Override
    public boolean hasMachineState() {
        if (this.timers instanceof StateHashContributor contributor && contributor.hasMachineState()) {
            return true;
        }

        if (this.regions instanceof StateHashContributor contributor && contributor.hasMachineState()) {
            return true;
        }

        for (RunningTrigger trigger : this.running) {
            if (trigger instanceof StateHashContributor contributor && contributor.hasMachineState()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Tests whether this part can write and read its state in its game: the timers, the regions and every running trigger are ready to
     * snapshot ({@link SnapshotContributor#isSnapshotReady}).
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        if (!SnapshotContributor.isSnapshotReady(this.timers) || !SnapshotContributor.isSnapshotReady(this.regions)) {
            return false;
        }

        for (RunningTrigger trigger : this.running) {
            if (!SnapshotContributor.isSnapshotReady(trigger)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or
     * changes only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and
     * writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for another
     * capture. A part made of other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that
     * answers {@code false} is written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * The timers, the regions and every running trigger must be ready ({@link SnapshotContributor#isConcurrentCaptureReady}).
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        if (!SnapshotContributor.isConcurrentCaptureReady(this.timers) || !SnapshotContributor.isConcurrentCaptureReady(this.regions)) {
            return false;
        }

        for (RunningTrigger trigger : this.running) {
            if (!SnapshotContributor.isConcurrentCaptureReady(trigger)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state: the timers and regions that are snapshot contributors, the number of running triggers and the
     * running triggers that are snapshot contributors in run order.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        if (this.timers instanceof SnapshotContributor contributor) {
            contributor.writeSnapshot(writer);
        }

        if (this.regions instanceof SnapshotContributor contributor) {
            contributor.writeSnapshot(writer);
        }

        writer.writeInt(this.running.length);

        for (RunningTrigger trigger : this.running) {
            if (trigger instanceof SnapshotContributor contributor) {
                contributor.writeSnapshot(writer);
            }
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another number of timers or triggers
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        if (this.timers instanceof SnapshotContributor contributor) {
            contributor.readSnapshot(reader);
        }

        if (this.regions instanceof SnapshotContributor contributor) {
            contributor.readSnapshot(reader);
        }

        reader.readLength(this.running.length);

        for (RunningTrigger trigger : this.running) {
            if (trigger instanceof SnapshotContributor contributor) {
                contributor.readSnapshot(reader);
            }
        }
    }

    private void runTrigger(@NotNull Context attachedContext, @NotNull RunningTrigger running) {
        TriggerRecords records = running.getTrigger().getRecords();

        if (!running.isRunningActions()) {
            for (int index = 0; index < records.getConditionCount(); index++) {
                if (!records.getCondition(index).test(attachedContext)) {
                    return;
                }
            }

            running.setRunningActions(true);
        }

        for (int index = running.getActionIndex(); index < records.getActionCount(); index++) {
            if (!records.getAction(index).execute(attachedContext, running)) {
                running.setActionIndex(index);

                return;
            }
        }

        running.setActionIndex(0);
        running.setRunningActions(false);
        running.setDone(!running.isRepeating());
    }
}
