package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the {@link Trigger}s of a game, the objects of their conditions and actions: the engine default {@link TriggerSystem}. A mod registers it
 * under {@link TriggerSystem#KEY} with its triggers (for example the map's, or {@link StandardTriggerUtils#createAnnihilation}) and lists it as a
 * tick phase.
 * {@snippet :
 * builder.useSystem(TriggerSystem.KEY, context -> new StandardTriggerSystem.Builder().addTriggers(StandardTriggerUtils.createAnnihilation()).build())
 *        .addTickPhase(TriggerSystem.KEY);
 *}
 * <p>
 * When the system is attached, every trigger gets one {@link RunningTrigger} per player it runs for: in ascending player slot order, the triggers of
 * a slot in definition order; a trigger for all players runs for every setup slot that is not {@link ControllerKind#NEUTRAL}. The running triggers
 * are {@link StandardRunningTrigger}s, or the game's own over the execution state in its memory ({@link Builder#setRunningTriggerFactory}). The
 * phase runs in the running ticks whose game time is a multiple of the interval ({@link #getSchedule()}): it counts the timers
 * ({@link TriggerTimers}: the standard timers of the builder's count, or the game's own ones, {@link Builder#setTimers}) down by the interval,
 * counts every wait of the running triggers ({@link RunningTrigger#getWait()}) down once by the time of the interval in the wait unit
 * ({@link TriggerContext#getWaitCountdown()}: ticks, or the game's own unit, {@link Builder#setWaitUnit}), a wait that several running triggers
 * share once for all of them, then runs every running trigger in that order whose player still plays in the outcome of the game
 * ({@link GameOutcome}, {@link PlayerOutcome#PLAYING}) and that is not done. A trigger whose actions do not run
 * ({@link RunningTrigger#isRunningActions()}) tests its conditions in list order up to the first that does not hold; once they all hold, its
 * actions run. A trigger whose actions run runs them from the action it resumes at, in list order, up to the first that does not finish, where
 * the next run resumes without testing the conditions, also at the first action. A trigger whose actions all finished starts over with its
 * conditions if it repeats, and is done otherwise. The conditions and actions are read from the trigger's records on every run
 * ({@link TriggerRecords}), so records the game changes while it runs take effect at once; the execution state is read from the running trigger
 * on every run, so a change the game writes into its own running triggers takes effect at once too.
 * <p>
 * The context of the conditions and actions has all optional services: the timers ({@link TriggerContext#findTimers}), the messages
 * ({@link TriggerContext#findMessages}), whose {@link #MESSAGE} hooks receive the messages of the triggers in registration order, and the regions
 * ({@link TriggerContext#findRegions}: the standard regions over the builder's movable regions, none by default, or the game's own ones,
 * {@link Builder#setRegions}).
 * <p>
 * Determinism contract: the phase walks the running triggers in the order above, draws no random value itself and allocates nothing. The
 * timers, the regions and the running triggers in run order are mixed into the state hash when they are a {@link StateHashContributor}, and
 * snapshotted when they are a {@link SnapshotContributor} (the standard ones are all both, the running triggers with their own waits); the
 * game's own timers, regions, running triggers and waits are covered by the game's state. One of them that cannot write its state in the game
 * ({@link SnapshotContributor#canSnapshot()}) or mixes state into the hash without writing it makes the system unable to as well.
 */
public final class StandardTriggerSystem implements TriggerSystem, StateHashContributor, SnapshotContributor, TickPhase {
    /**
     * The number of timers unless the builder sets another.
     */
    public static final int DEFAULT_TIMER_COUNT = 8;
    /**
     * The point the messages of triggers go to ({@link HookComposition#EVERY_IN_ORDER}).
     */
    public static final @NotNull HookPoint<TriggerMessageHook> MESSAGE = HookPoint.of("trigger.message", TriggerMessageHook.class,
                                                                                      HookComposition.EVERY_IN_ORDER);

    /**
     * Builds {@link StandardTriggerSystem} instances: the triggers, the interval, the timers, the regions, the wait unit and the running triggers.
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
         * Creates a {@link Builder} instance without triggers that runs every tick with {@value #DEFAULT_TIMER_COUNT} standard timers, standard
         * regions that move none, waits in ticks ({@link TriggerWaitUnit#TICKS}) and {@link StandardRunningTrigger}s.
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
         * Sets the number of standard timers the conditions and actions read and set ({@link StandardTriggerTimers}).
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
         * Sets the timers of the one game whose system this builder builds, in place of the standard timers: for example timers that live in the
         * game's own memory. The system hashes and snapshots them only when they are a {@link StateHashContributor} or a
         * {@link SnapshotContributor}; otherwise the state of the game they live in covers them.
         *
         * @param timers the timers of the game
         * @return this instance for chaining
         */
        public @NotNull Builder setTimers(@NotNull TriggerTimers timers) {
            this.timers = timers;

            return this;
        }

        /**
         * Sets the regions the standard regions of every built system move ({@link StandardTriggerRegions}), such as the locations of the map;
         * the other regions never move.
         *
         * @param movableRegions the regions, in a fixed order, each once
         * @return this instance for chaining
         */
        public @NotNull Builder setMovableRegions(@NotNull List<? extends @NotNull WorldRegion> movableRegions) {
            this.movableRegions = List.copyOf(movableRegions);

            return this;
        }

        /**
         * Sets the regions of the one game whose system this builder builds, in place of the standard regions: for example regions that live in
         * the game's own memory. The system hashes and snapshots them only when they are a {@link StateHashContributor} or a
         * {@link SnapshotContributor}; otherwise the state of the game they live in covers them.
         *
         * @param regions the regions of the game
         * @return this instance for chaining
         */
        public @NotNull Builder setRegions(@NotNull TriggerRegions regions) {
            this.regions = regions;

            return this;
        }

        /**
         * Sets the wait unit of the triggers: the time the system counts the waits down by in each update is the time of its interval in that
         * unit ({@link TriggerContext#getWaitCountdown()}), and the wait actions' times and the remaining waits are in it.
         *
         * @param waitUnit converts the ticks of the interval into the time of an update
         * @return this instance for chaining
         */
        public @NotNull Builder setWaitUnit(@NotNull TriggerWaitUnit waitUnit) {
            this.waitUnit = waitUnit;

            return this;
        }

        /**
         * Sets how the system of the one game whose system this builder builds creates the running trigger of each trigger and player, in place
         * of {@link StandardRunningTrigger}s: for example running triggers over the execution flags, action cursor and wait that live in the
         * game's own memory. The system reads and writes their state on every run and hashes and snapshots a running trigger only when it is a
         * {@link StateHashContributor} or a {@link SnapshotContributor}; otherwise the state of the game it lives in covers it.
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
     * Carries the game, the current player, the wait countdown, the timers, the regions and the message hooks to the conditions and actions; it
     * is also the messages service of the context.
     */
    private static final class Context implements TriggerContext, TriggerMessages {
        private final @NotNull Game game;
        private final int interval;
        private final @NotNull TriggerWaitUnit waitUnit;

        private final @NotNull TriggerTimers timers;
        private final @NotNull TriggerRegions regions;
        private final @NotNull HookList<TriggerMessageHook> messageHooks;

        private @Nullable Player currentPlayer;

        private Context(@NotNull Game game, int interval, @NotNull TriggerWaitUnit waitUnit, @NotNull TriggerTimers timers,
                        @NotNull TriggerRegions regions, @NotNull HookList<TriggerMessageHook> messageHooks) {
            this.game     = game;
            this.interval = interval;
            this.waitUnit = waitUnit;

            this.timers       = timers;
            this.regions      = regions;
            this.messageHooks = messageHooks;

            this.currentPlayer = null;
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
        public @Nullable Player getCurrentPlayer() {
            return this.currentPlayer;
        }

        private void setCurrentPlayer(@Nullable Player currentPlayer) {
            this.currentPlayer = currentPlayer;
        }

        /**
         * Returns the time by which the trigger system counts the waits of its running triggers down in the update that runs ({@link TriggerWait}),
         * in the wait unit of its triggers: the unit of the wait actions' times
         * ({@link org.fogofwarlabs.sc4j.engine.trigger.action.WaitAction}) and of the remaining waits. A game whose waits count another unit than
         * ticks gives the time of an update in its unit, which may change from one update to the next, such as the duration of a tick at the
         * game speed.
         * <p>
         * Returns the time of the system's interval in its wait unit ({@link Builder#setWaitUnit}), converted at every call.
         *
         * @return the time of the update, in the wait unit
         */
        @Override
        public int getWaitCountdown() {
            return this.waitUnit.convertTicks(this.game, this.interval);
        }


        /**
         * Finds the timers of the trigger system.
         * <p>
         * Always returns the timers of the standard trigger system.
         *
         * @return the timers
         */
        @Override
        public @NotNull TriggerTimers findTimers() {
            return this.timers;
        }

        /**
         * Finds where the game moved the regions of its triggers.
         * <p>
         * Always returns the regions of the standard trigger system.
         *
         * @return the regions
         */
        @Override
        public @NotNull TriggerRegions findRegions() {
            return this.regions;
        }

        /**
         * Finds where the messages of triggers go.
         * <p>
         * Always returns this context, which passes the messages to the {@link #MESSAGE} hooks.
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
         * The {@link #MESSAGE} hooks receive it in registration order.
         *
         * @param player the player the message is for
         * @param text   the text
         */
        @Override
        public void displayMessage(@NotNull Player player, @NotNull String text) {
            for (int index = 0; index < this.messageHooks.size(); index++) {
                this.messageHooks.get(index).onMessage(player, text);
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

    private StandardTriggerSystem(@NotNull Builder builder) {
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
     * @return the ticks the triggers run in: the running ticks at the interval of the settings ({@link Builder#setInterval})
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
     * @return where the game moved the regions of its triggers, which the conditions and actions read and the actions move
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
     * Creates the context with the message hooks and the running triggers in run order, each with the builder's running trigger factory, and
     * takes their waits, each wait once in the order of its first running trigger; a wait is told from the waits taken before by identity,
     * searched from the last taken, so the waits that the triggers of one owner share next to each other are found at once.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        List<RunningTrigger> created = new ArrayList<>();
        List<TriggerWait> createdWaits = new ArrayList<>();

        this.context = new Context(game, this.interval, this.waitUnit, this.timers, this.regions, game.getHooks(MESSAGE));

        for (Player player : game.getPlayers()) {
            PlayerSlot slot = game.findSlot(player);

            if (slot == null || slot.getControllerKind() == ControllerKind.NEUTRAL) {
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
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Counts the timers down by the interval and every wait once by the context's wait countdown and runs the triggers, as the class description
     * says; the schedule runs it in the ticks of the interval ({@link #getSchedule()}).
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
     * Mixes this part of the simulation state into the hash: the timers, the regions and, in run order, the running triggers that contribute to it.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        if (this.timers instanceof StateHashContributor contributor) {
            contributor.contributeStateHash(hash);
        }

        if (this.regions instanceof StateHashContributor contributor) {
            contributor.contributeStateHash(hash);
        }

        for (RunningTrigger trigger : this.running) {
            if (trigger instanceof StateHashContributor contributor) {
                contributor.contributeStateHash(hash);
            }
        }
    }

    /**
     * Tests whether this part can write and read its state in its game: the timers, the regions and every running trigger can when they are a
     * {@link SnapshotContributor}, and none of them that is a {@link StateHashContributor} lacks the snapshot.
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
     * Writes this part of the simulation state: the timers and the regions that are snapshot contributors, the number of running triggers and,
     * in run order, the progress of the running triggers that are snapshot contributors.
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
