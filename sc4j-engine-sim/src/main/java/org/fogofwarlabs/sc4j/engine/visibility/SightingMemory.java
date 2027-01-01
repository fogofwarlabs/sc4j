package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Holds what one player last saw of the units of other players: one {@link Sighting} per remembered unit, in the order the player first saw
 * them. A sighting keeps the unit's look from the game's animation and movement systems; without them it shows no visual and faces up.
 * <p>
 * {@link #update} adds the units the player sees that the memory remembers, or refreshes their sightings. It drops each other sighting whose
 * ground the player sees again, since the unit is no longer seen there, and each other sighting older than the duration. The ground of a sighting
 * is the cell of its position and every cell its bounds overlap, as for a unit ({@link VisibilitySystem#isUnitVisible}). The {@link Builder}
 * sets which units are remembered, by default the units of a type with {@link UnitTag#STRUCTURE}, and for how long, by default until the player
 * sees the ground again.
 * <p>
 * The memory only reads the game, and the simulation never reads it: its holder keeps it, updates it after each tick and carries it in a state
 * of its own. Its values form a local section of a state snapshot ({@link LocalSnapshotContributor}).
 */
public class SightingMemory implements LocalSnapshotContributor {
    /**
     * The duration of a sighting that only a sight of its ground ends.
     */
    public static final int UNLIMITED_DURATION = Integer.MAX_VALUE;

    /**
     * The fewest bytes one sighting takes in a state snapshot: the unit reference, then the unit index, type, owner, position, bounds, visual
     * type, animation kind, visual frame, heading step and game time.
     */
    private static final int SIGHTING_SNAPSHOT_SIZE = Long.BYTES + 14 * Integer.BYTES;
    /**
     * The directions of a unit in a game without motion state.
     */
    private static final @NotNull DirectionResolution UNMOVED_DIRECTIONS = new DirectionResolution(4);

    /**
     * Builds {@link SightingMemory} instances.
     */
    public static final class Builder {
        private @Nullable UnitFilter unitFilter;
        private int duration;

        /**
         * Creates a {@link Builder} instance that remembers the units of a type with {@link UnitTag#STRUCTURE} until the player sees their
         * ground again.
         */
        public Builder() {
            this.unitFilter = null;
            this.duration   = UNLIMITED_DURATION;
        }

        /**
         * Sets which units the memory remembers.
         *
         * @param unitFilter the filter of the remembered units, or {@code null} for the units of a type with {@link UnitTag#STRUCTURE}
         * @return this instance for chaining
         */
        public @NotNull Builder setUnitFilter(@Nullable UnitFilter unitFilter) {
            this.unitFilter = unitFilter;

            return this;
        }

        /**
         * Sets how long the memory keeps a sighting the player does not see again.
         *
         * @param duration the game ticks after the last sight, or {@link #UNLIMITED_DURATION}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the duration is not positive
         */
        public @NotNull Builder setDuration(int duration) {
            if (duration <= 0) {
                throw Exceptions.newIllegalArgumentException("A sighting duration must be positive: {0}", duration);
            }

            this.duration = duration;

            return this;
        }

        /**
         * Builds a {@link SightingMemory} instance of a player of a game, which remembers nothing yet.
         *
         * @param game   the game
         * @param player the player whose sight the memory keeps
         * @return the built {@link SightingMemory} instance
         */
        public @NotNull SightingMemory build(@NotNull Game game, @NotNull Player player) {
            return new SightingMemory(this, game, player);
        }
    }

    private static @NotNull UnitFilter createStructureFilter(@NotNull TypeTable<UnitType> table) {
        return unit -> {
            UnitType type = unit.findType();

            return type != null && table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE);
        };
    }


    private final @NotNull Game game;
    private final @NotNull Player player;

    private final @NotNull UnitFilter unitFilter;
    private final int duration;

    private final @NotNull EntityPool<Unit> units;
    private final @NotNull TypeTable<UnitType> unitTypes;
    private final @NotNull UnitBounds bounds;
    private final @Nullable VisualState visuals;
    private final @Nullable MotionState motion;
    private final @NotNull DirectionResolution directions;
    private final @NotNull GroundSight ground;

    private final @NotNull List<@NotNull Sighting> sightings;
    private final @NotNull List<@NotNull Sighting> sightingList;

    private @Nullable Sighting @NotNull [] unitSightings;

    /**
     * Creates a {@link SightingMemory} instance with the settings of a builder, which remembers nothing yet.
     *
     * @param builder the builder
     * @param game    the game
     * @param player  the player whose sight the memory keeps
     */
    protected SightingMemory(@NotNull Builder builder, @NotNull Game game, @NotNull Player player) {
        UnitFilter filter = builder.unitFilter;
        EntityPool<Unit> pool = game.getPool(Unit.KIND);
        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);
        AnimationSystem animation = game.findSystem(AnimationSystem.KEY);
        MovementSystem movement = game.findSystem(MovementSystem.KEY);
        MotionState motionState = movement != null ? movement.findMotionState() : null;

        this.game   = game;
        this.player = player;

        this.unitFilter = filter != null ? filter : createStructureFilter(table);
        this.duration   = builder.duration;

        this.units      = pool;
        this.unitTypes  = table;
        this.bounds     = game.getUnitBounds();
        this.visuals    = animation != null ? animation.findVisuals(Unit.KIND) : null;
        this.motion     = motionState;
        this.directions = motionState != null ? motionState.getDirectionResolution() : UNMOVED_DIRECTIONS;
        this.ground     = new GroundSight(game);

        this.sightings    = new ArrayList<>();
        this.sightingList = Collections.unmodifiableList(this.sightings);

        this.unitSightings = new Sighting[pool.getIndexBase() + pool.getCapacity()];
    }

    /**
     * @return the player whose sight the memory keeps
     */
    public @NotNull Player getPlayer() {
        return this.player;
    }

    /**
     * @return the sightings in the order the player first saw their units, a read-only list that follows the memory
     */
    public @NotNull List<@NotNull Sighting> getSightings() {
        return this.sightingList;
    }

    /**
     * @return the game ticks the memory keeps a sighting after the last sight, or {@link #UNLIMITED_DURATION}
     */
    public int getDuration() {
        return this.duration;
    }


    /**
     * Finds the sighting of a unit.
     *
     * @param unit the unit
     * @return the sighting, or {@code null} if the memory holds none of the unit in its current pool slot
     */
    public @Nullable Sighting findSighting(@NotNull Unit unit) {
        int index = unit.getIndex();
        Sighting sighting = index < this.unitSightings.length ? this.unitSightings[index] : null;

        return sighting != null && this.units.contains(unit) && sighting.getUnitReference() == this.units.encodeRef(unit) ? sighting : null;
    }

    /**
     * Finds the sighting whose bounds hold a world position, edges inclusive, and whose bottom edge is lowest, the first among equals.
     *
     * @param x the world x
     * @param y the world y
     * @return the sighting, or {@code null} if no sighting holds the position
     */
    public @Nullable Sighting findSightingAt(int x, int y) {
        Sighting found = null;

        for (int index = 0; index < this.sightings.size(); index++) {
            Sighting sighting = this.sightings.get(index);

            if (sighting.contains(x, y) && (found == null || sighting.getBottom() > found.getBottom())) {
                found = sighting;
            }
        }

        return found;
    }

    /**
     * Updates the memory from the player's current sight: adds or refreshes the sighting of each remembered unit of another player that the
     * player sees, in pool allocation order, then drops each other sighting of which the player sees any part of the ground or whose last sight
     * is the duration or longer ago.
     *
     * @param visibility the visibility of the game
     */
    public void update(@NotNull VisibilitySystem visibility) {
        int time = this.game.getClock().getGameTime();

        for (int index = 0; index < this.sightings.size(); index++) {
            this.sightings.get(index).setSeen(false);
        }

        for (Unit unit = this.units.findFirstUsed(); unit != null; unit = this.units.findNextUsed(unit)) {
            if (this.isRemembered(unit) && visibility.isUnitVisible(this.player, unit)) {
                this.see(unit, time);
            }
        }

        int kept = 0;

        for (int index = 0; index < this.sightings.size(); index++) {
            Sighting sighting = this.sightings.get(index);
            boolean expired = time - sighting.getSeenTime() >= this.duration;

            if (!sighting.isSeen() && (expired || this.isGroundVisible(visibility, sighting))) {
                this.forget(sighting);
            } else {
                this.sightings.set(kept++, sighting);
            }
        }

        this.sightings.subList(kept, this.sightings.size()).clear();
    }

    /**
     * Drops every sighting.
     */
    public void clear() {
        this.sightings.clear();
        Arrays.fill(this.unitSightings, null);
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.sightings.size());

        for (int index = 0; index < this.sightings.size(); index++) {
            Sighting sighting = this.sightings.get(index);

            writer.writeLong(sighting.getUnitReference());
            writer.writeInt(sighting.getUnitIndex());
            writer.writeType(sighting.getType());
            writer.writePlayer(sighting.findOwner());
            writer.writeInt(sighting.getX());
            writer.writeInt(sighting.getY());
            writer.writeInt(sighting.getLeft());
            writer.writeInt(sighting.getTop());
            writer.writeInt(sighting.getRight());
            writer.writeInt(sighting.getBottom());
            writer.writeType(sighting.findVisualType());
            writer.writeType(sighting.findAnimationKind());
            writer.writeInt(sighting.getVisualFrame());
            writer.writeInt(sighting.getHeading().getStep());
            writer.writeInt(sighting.getSeenTime());
        }
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this part
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        int stepCount = this.directions.getStepCount();
        int count = reader.readCount(SIGHTING_SNAPSHOT_SIZE);

        this.clear();

        for (int sightingIndex = 0; sightingIndex < count; sightingIndex++) {
            long unitReference = reader.readLong();
            int unitIndex = reader.readInt();
            UnitType type = reader.readType(UnitType.KIND);
            Player owner = reader.readPlayer();

            if (type == null || unitIndex < 0) {
                throw Exceptions.newIOException("The state snapshot holds a sighting without type or with the unit index {0}.", unitIndex);
            }

            Sighting sighting = new Sighting(this.units, this.unitTypes, unitReference, unitIndex, type, this.directions.get(0));

            sighting.place(reader.readInt(), reader.readInt(), reader.readInt(), reader.readInt(), reader.readInt(), reader.readInt());

            VisualType visualType = reader.readType(VisualType.KIND);
            AnimationKind animationKind = reader.readType(AnimationKind.KIND);
            int visualFrame = reader.readInt();
            int headingStep = reader.readInt();

            if (headingStep < 0 || headingStep >= stepCount) {
                throw Exceptions.newIOException("The state snapshot holds a sighting heading step {0} of {1}.", headingStep, stepCount);
            }

            sighting.pose(visualType, animationKind, visualFrame, this.directions.get(headingStep));
            sighting.show(type, owner, reader.readInt());

            this.sightings.add(sighting);

            if (this.units.resolveEncoded(unitReference) != null) {
                this.ensureUnitIndex(unitIndex);
                this.unitSightings[unitIndex] = sighting;
            }
        }
    }

    /**
     * Checks whether the memory remembers a unit: a placed unit in the game with a type, of another player, that the filter accepts.
     *
     * @param unit the unit
     * @return {@code true} if the memory remembers the unit, {@code false} otherwise
     */
    protected boolean isRemembered(@NotNull Unit unit) {
        return unit.isInGame() && unit.findType() != null && unit.findOwner() != this.player && this.bounds.isPlaced(unit) &&
               this.unitFilter.accepts(unit);
    }

    /**
     * Adds or refreshes the sighting of a seen unit.
     */
    private void see(@NotNull Unit unit, int time) {
        UnitType type = unit.findType();
        VisualState visualState = this.visuals;
        MotionState motionState = this.motion;
        int index = unit.getIndex();
        long reference = this.units.encodeRef(unit);
        Direction heading = motionState != null ? motionState.getHeading(unit) : this.directions.get(0);

        if (type == null) {
            return;
        }

        this.ensureUnitIndex(index);

        Sighting sighting = this.unitSightings[index];

        if (sighting == null || sighting.getUnitReference() != reference) {
            sighting = new Sighting(this.units, this.unitTypes, reference, index, type, heading);

            this.sightings.add(sighting);
            this.unitSightings[index] = sighting;
        }

        sighting.show(type, unit.findOwner(), time);

        if (visualState != null) {
            sighting.pose(visualState.findVisualType(unit), visualState.findAnimationKind(unit), visualState.getFrame(unit), heading);
        } else {
            sighting.pose(null, null, 0, heading);
        }

        sighting.place(unit.getPositionX(), unit.getPositionY(),
                       this.bounds.getLeft(unit), this.bounds.getTop(unit), this.bounds.getRight(unit), this.bounds.getBottom(unit));
        sighting.setSeen(true);
    }

    /**
     * Checks whether the player sees any part of the ground the unit covered when seen.
     */
    private boolean isGroundVisible(@NotNull VisibilitySystem visibility, @NotNull Sighting sighting) {
        return visibility.isVisible(this.player, sighting.getX(), sighting.getY()) ||
               this.ground.isVisible(visibility, this.player, sighting.getLeft(), sighting.getTop(), sighting.getRight(), sighting.getBottom());
    }

    private void forget(@NotNull Sighting sighting) {
        int index = sighting.getUnitIndex();

        if (index < this.unitSightings.length && this.unitSightings[index] == sighting) {
            this.unitSightings[index] = null;
        }
    }

    private void ensureUnitIndex(int index) {
        if (index >= this.unitSightings.length) {
            this.unitSightings = Arrays.copyOf(this.unitSightings, Math.max(index + 1, 2 * this.unitSightings.length));
        }
    }
}
