package org.fogofwarlabs.sc4j.engine.status;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.StatusType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the statuses of units in unit columns and runs the behavior of each status kind: the default {@link StatusSystem}. A game registers it
 * and its phase:
 * {@snippet :
 * builder.useSystem(StatusSystem.KEY, context -> new StandardStatusSystem.Builder().setBehavior(burning, new BurningBehavior()).build())
 *        .addTickPhaseAfter(OrderSystem.KEY, StatusSystem.KEY);
 *}
 * <p>
 * An apply to a status that is not active sets the strength, the time and the source of the apply. An apply to an active status keeps the larger
 * strength and the longer time of the status and the apply, and the source of the apply. A status kind without behavior
 * ({@link Builder#setBehavior}) only keeps these values.
 * <p>
 * The phase ({@link #run}) visits the units in the game in slot order, and the active statuses of each in content registration order: it calls the
 * behavior's {@link StatusBehavior#update}, then counts the time down by one tick; a status whose time reaches {@code 0} ends. A status that an
 * apply makes active calls {@link StatusBehavior#start}; a status that ends clears its strength and source, then calls
 * {@link StatusBehavior#end}. A unit that leaves the game keeps its statuses without end and they count down no more; apply, remove and the
 * setters change nothing on it. They are cleared when its slot is allocated again.
 * <p>
 * The events ({@link StatusAppliedEvent}, {@link StatusEndedEvent}) are filled only while they have a listener.
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached. Its state is in its unit columns.
 */
public class StandardStatusSystem implements StatusSystem, TickPhase {
    /**
     * The name of the unit column of the strengths, one value per status kind.
     */
    private static final @NotNull String STRENGTH_NAME = "statuses.strength";
    /**
     * The name of the unit column of the remaining times, one value per status kind.
     */
    private static final @NotNull String REMAINING_TIME_NAME = "statuses.remaining-time";
    /**
     * The name of the unit column of the source player indices, one value per status kind.
     */
    private static final @NotNull String SOURCE_NAME = "statuses.source";

    /**
     * The column value of no source player.
     */
    private static final int NO_PLAYER = -1;

    /**
     * Builds {@link StandardStatusSystem} instances: the behavior of each status kind.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull StatusType> statuses;
        private final @NotNull List<@NotNull StatusBehavior> behaviors;

        /**
         * Creates a {@link Builder} instance without behaviors.
         */
        public Builder() {
            this.statuses  = new ArrayList<>();
            this.behaviors = new ArrayList<>();
        }

        /**
         * Sets the behavior of a status kind, replacing a previous one; the kind must be registered in the content of each game.
         *
         * @param status   the status kind
         * @param behavior the behavior
         * @return this instance for chaining
         */
        public @NotNull Builder setBehavior(@NotNull StatusType status, @NotNull StatusBehavior behavior) {
            int index = this.statuses.indexOf(status);

            if (index >= 0) {
                this.behaviors.set(index, behavior);
            } else {
                this.statuses.add(status);
                this.behaviors.add(behavior);
            }

            return this;
        }

        /**
         * Builds a {@link StandardStatusSystem} instance with these behaviors.
         *
         * @return the built {@link StandardStatusSystem} instance
         */
        public @NotNull StandardStatusSystem build() {
            return new StandardStatusSystem(this);
        }
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard status system is not attached.");
        }

        return value;
    }


    private final @NotNull List<@NotNull StatusType> behaviorStatuses;
    private final @NotNull List<@NotNull StatusBehavior> registeredBehaviors;

    private @Nullable ColumnKey<IntColumn> strengthKey;
    private @Nullable ColumnKey<IntColumn> remainingTimeKey;
    private @Nullable ColumnKey<IntColumn> sourceKey;

    private @Nullable Game game;
    private @Nullable EntityPool<Unit> units;
    private @Nullable TypeRegistry<StatusType> statuses;
    private @Nullable StatusBehavior @Nullable [] behaviors;

    private @Nullable IntColumn strengths;
    private @Nullable IntColumn remainingTimes;
    private @Nullable IntColumn sources;

    private @Nullable EventChannel<StatusAppliedEvent> applied;
    private @Nullable EventChannel<StatusEndedEvent> ended;

    /**
     * Creates a {@link StandardStatusSystem} instance without behaviors; it serves nothing until it is attached.
     */
    public StandardStatusSystem() {
        this(new Builder());
    }

    /**
     * Creates a {@link StandardStatusSystem} instance with the behaviors of a builder.
     *
     * @param builder the builder
     */
    protected StandardStatusSystem(@NotNull Builder builder) {
        this.behaviorStatuses    = List.copyOf(builder.statuses);
        this.registeredBehaviors = List.copyOf(builder.behaviors);

        this.strengthKey      = null;
        this.remainingTimeKey = null;
        this.sourceKey        = null;

        this.game      = null;
        this.units     = null;
        this.statuses  = null;
        this.behaviors = null;

        this.strengths      = null;
        this.remainingTimes = null;
        this.sources        = null;

        this.applied = null;
        this.ended   = null;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: the strength, the remaining time and the source player of each status kind of the content.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        int width = Math.max(1, registrar.getContentDefinition().getTypes(StatusType.KIND).getCount());
        ColumnKey<IntColumn> strengthColumn = ColumnKey.ofInts(STRENGTH_NAME, width, 0, ColumnReset.ON_ALLOCATE);
        ColumnKey<IntColumn> remainingTimeColumn = ColumnKey.ofInts(REMAINING_TIME_NAME, width, 0, ColumnReset.ON_ALLOCATE);
        ColumnKey<IntColumn> sourceColumn = ColumnKey.ofInts(SOURCE_NAME, width, NO_PLAYER, ColumnReset.ON_ALLOCATE);

        this.strengthKey      = strengthColumn;
        this.remainingTimeKey = remainingTimeColumn;
        this.sourceKey        = sourceColumn;

        registrar.addColumn(Unit.KIND, strengthColumn);
        registrar.addColumn(Unit.KIND, remainingTimeColumn);
        registrar.addColumn(Unit.KIND, sourceColumn);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit pool and its columns, the status kinds of the content, the behavior of each kind and the channels of its events.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of {@link #declareColumns} or a behavior names an unregistered status kind
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);
        TypeRegistry<StatusType> statusKinds = game.getContent().getDefinition().getTypes(StatusType.KIND);
        StatusBehavior[] kindBehaviors = new StatusBehavior[statusKinds.getCount()];

        for (int index = 0; index < this.behaviorStatuses.size(); index++) {
            kindBehaviors[statusKinds.requireIndex(this.behaviorStatuses.get(index))] = this.registeredBehaviors.get(index);
        }

        this.game      = game;
        this.units     = pool;
        this.statuses  = statusKinds;
        this.behaviors = kindBehaviors;

        this.strengths      = pool.getColumn(requireAttached(this.strengthKey));
        this.remainingTimes = pool.getColumn(requireAttached(this.remainingTimeKey));
        this.sources        = pool.getColumn(requireAttached(this.sourceKey));

        EventBus events = game.getEvents();

        this.applied = events.getChannel(StatusAppliedEvent.TYPE);
        this.ended   = events.getChannel(StatusEndedEvent.TYPE);
    }


    /**
     * Checks whether a unit holds a status.
     *
     * @param unit   the unit
     * @param status the status kind
     * @return {@code true} if the remaining time of the status is above {@code 0}, {@code false} otherwise
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean isActive(@NotNull Unit unit, @NotNull StatusType status) {
        return requireAttached(this.remainingTimes).get(unit.getIndex(), this.requireSlot(status)) > 0;
    }

    /**
     * Returns the strength of a status of a unit.
     *
     * @param unit   the unit
     * @param status the status kind
     * @return the strength, {@code 0} for a status that is not active
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getStrength(@NotNull Unit unit, @NotNull StatusType status) {
        return requireAttached(this.strengths).get(unit.getIndex(), this.requireSlot(status));
    }

    /**
     * Sets the strength of an active status of a unit; a status that is not active or of a unit that is not in the game stays as it is.
     *
     * @param unit     the unit
     * @param status   the status kind
     * @param strength the strength
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setStrength(@NotNull Unit unit, @NotNull StatusType status, int strength) {
        int slot = this.requireSlot(status);
        int index = unit.getIndex();

        if (unit.isInGame() && requireAttached(this.remainingTimes).get(index, slot) > 0) {
            requireAttached(this.strengths).set(index, slot, strength);
        }
    }

    /**
     * Returns the remaining time of a status of a unit.
     *
     * @param unit   the unit
     * @param status the status kind
     * @return the ticks until the status ends, {@code 0} for a status that is not active
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public int getRemainingTime(@NotNull Unit unit, @NotNull StatusType status) {
        return requireAttached(this.remainingTimes).get(unit.getIndex(), this.requireSlot(status));
    }

    /**
     * Sets the remaining time of an active status of a unit; a status that is not active or of a unit that is not in the game stays as it is. A
     * time of {@code 0} ends the status as {@link #remove} does.
     *
     * @param unit   the unit
     * @param status the status kind
     * @param time   the ticks until the status ends, at least {@code 0}
     * @throws IllegalArgumentException if the status kind is not registered in the game's content or the time is negative
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setRemainingTime(@NotNull Unit unit, @NotNull StatusType status, int time) {
        if (time < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid status time: {0}", time);
        }

        IntColumn remaining = requireAttached(this.remainingTimes);
        int slot = this.requireSlot(status);
        int index = unit.getIndex();

        if (!unit.isInGame() || remaining.get(index, slot) <= 0) {
            return;
        }

        if (time == 0) {
            this.end(unit, slot);
        } else {
            remaining.set(index, slot, time);
        }
    }

    /**
     * Finds the player that applied a status of a unit.
     *
     * @param unit   the unit
     * @param status the status kind
     * @return the player of the latest apply, or {@code null} for a status that is not active or that was applied without player
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable Player findSource(@NotNull Unit unit, @NotNull StatusType status) {
        int playerIndex = requireAttached(this.sources).get(unit.getIndex(), this.requireSlot(status));

        return playerIndex != NO_PLAYER ? requireAttached(this.game).getPlayer(playerIndex) : null;
    }


    /**
     * Applies a status to a unit for a time, then publishes a {@link StatusAppliedEvent}. How an apply combines with a status the unit already
     * holds is the rule of the implementation; a listener of the event changes the result with {@link #setStrength} and {@link #setRemainingTime}.
     * An apply to a unit that is not in the game changes nothing and publishes nothing.
     * <p>
     * An apply to an active status keeps the larger strength and the longer time; one that makes the status active starts its behavior.
     *
     * @param unit     the unit
     * @param status   the status kind
     * @param strength the strength
     * @param time     the ticks the status lasts, at least {@code 1}
     * @param source   the player that applies the status, or {@code null} for none
     * @throws IllegalArgumentException if the status kind is not registered in the game's content or the time is below {@code 1}
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void apply(@NotNull Unit unit, @NotNull StatusType status, int strength, int time, @Nullable Player source) {
        if (time < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid status time: {0}", time);
        }

        IntColumn strengthColumn = requireAttached(this.strengths);
        IntColumn remaining = requireAttached(this.remainingTimes);
        int slot = this.requireSlot(status);

        if (!unit.isInGame()) {
            return;
        }

        int index = unit.getIndex();
        int previousStrength = strengthColumn.get(index, slot);
        int previousTime = remaining.get(index, slot);
        boolean active = previousTime > 0;

        strengthColumn.set(index, slot, active ? Math.max(previousStrength, strength) : strength);
        remaining.set(index, slot, Math.max(previousTime, time));
        requireAttached(this.sources).set(index, slot, source != null ? source.getIndex() : NO_PLAYER);

        StatusBehavior behavior = requireAttached(this.behaviors)[slot];

        if (!active && behavior != null) {
            behavior.start(requireAttached(this.game), unit, status);
        }

        EventChannel<StatusAppliedEvent> channel = requireAttached(this.applied);

        if (channel.isListened()) {
            StatusAppliedEvent event = channel.prepare();

            event.set(unit, status, strength, time, source, previousStrength, previousTime);
            channel.publish(event);
        }
    }

    /**
     * Ends an active status of a unit, then publishes a {@link StatusEndedEvent}; a status that is not active or of a unit that is not in the game
     * stays as it is.
     * <p>
     * Clears the strength and the source of the status, then ends its behavior.
     *
     * @param unit   the unit
     * @param status the status kind
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void remove(@NotNull Unit unit, @NotNull StatusType status) {
        int slot = this.requireSlot(status);

        if (unit.isInGame() && requireAttached(this.remainingTimes).get(unit.getIndex(), slot) > 0) {
            this.end(unit, slot);
        }
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Visits the units in the game in slot order and their active statuses in content registration order: runs the behavior of each status,
     * then counts its time down by one tick and ends the status whose time reaches {@code 0}. A status that the behavior or a listener ended
     * or whose unit left the game is not counted down.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        StatusBehavior[] kindBehaviors = requireAttached(this.behaviors);
        TypeRegistry<StatusType> statusKinds = requireAttached(this.statuses);
        EntityPool<Unit> pool = requireAttached(this.units);
        IntColumn remaining = requireAttached(this.remainingTimes);

        if (kindBehaviors.length == 0) {
            return;
        }

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index)) {
                this.update(game, pool.get(index), kindBehaviors, statusKinds, remaining);
            }
        }
    }

    /**
     * Runs the behaviors of the active statuses of a unit in the game and counts their times down.
     */
    private void update(@NotNull Game game, @NotNull Unit unit, @Nullable StatusBehavior @NotNull [] kindBehaviors,
                        @NotNull TypeRegistry<StatusType> statusKinds, @NotNull IntColumn remaining) {
        int index = unit.getIndex();

        for (int slot = 0; slot < kindBehaviors.length && unit.isInGame(); slot++) {
            if (remaining.get(index, slot) <= 0) {
                continue;
            }

            StatusBehavior behavior = kindBehaviors[slot];

            if (behavior != null) {
                behavior.update(game, unit, statusKinds.get(slot));
            }

            int time = remaining.get(index, slot);

            if (time <= 0 || !unit.isInGame()) {
                continue;
            }

            if (time == 1) {
                this.end(unit, slot);
            } else {
                remaining.set(index, slot, time - 1);
            }
        }
    }

    /**
     * Ends an active status: clears its values, ends its behavior and publishes the end.
     */
    private void end(@NotNull Unit unit, int slot) {
        StatusType status = requireAttached(this.statuses).get(slot);
        int index = unit.getIndex();

        requireAttached(this.remainingTimes).set(index, slot, 0);
        requireAttached(this.strengths).set(index, slot, 0);
        requireAttached(this.sources).set(index, slot, NO_PLAYER);

        StatusBehavior behavior = requireAttached(this.behaviors)[slot];

        if (behavior != null) {
            behavior.end(requireAttached(this.game), unit, status);
        }

        EventChannel<StatusEndedEvent> channel = requireAttached(this.ended);

        if (channel.isListened()) {
            StatusEndedEvent event = channel.prepare();

            event.set(unit, status);
            channel.publish(event);
        }
    }

    /**
     * Returns the column slot of a status kind: its index in the content.
     */
    private int requireSlot(@NotNull StatusType status) {
        return requireAttached(this.statuses).requireIndex(status);
    }
}
