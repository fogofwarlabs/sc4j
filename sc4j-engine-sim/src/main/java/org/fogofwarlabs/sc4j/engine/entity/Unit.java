package org.fogofwarlabs.sc4j.engine.entity;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the engine fields of a unit: owner, type and type index, position ({@link PositionedEntity}), lifecycle state
 * ({@link UnitLifecycleState}), while it dies the game time its slot is freed at, and whether it is on the map or inside another unit. A unit
 * in the game ({@link #isInGame()}) is neither {@link UnitLifecycleState#DYING} nor {@link UnitLifecycleState#REMOVED}.
 * <p>
 * A unit in the game is on the map ({@link #isInWorld()}) until it enters a container or leaves the map without one, and is on the map again
 * once it exits ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle#enterContainer},
 * {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle#exitContainer}). Off the map it keeps the position it had on the map; the place it
 * stands for is the position of its outermost container ({@link #findOutermostContainer()}). The game's unit lifecycle holds this state in the
 * state hash and the snapshot.
 * <p>
 * The owner, type, lifecycle state and containment change only through the game's
 * {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle}; the setters are internal. Per-unit system state lives in columns of
 * {@link #KIND}. A mod with fields of its own extends this class and sets its factory for {@link #KIND} in the game definition.
 */
public class Unit extends PositionedEntity {
    /**
     * The engine kind of the units, buildings and resources included.
     */
    public static final @NotNull EntityKind<Unit> KIND = new EntityKind<>("units", Unit::new);

    /**
     * The lifecycle states by ordinal.
     */
    private static final @NotNull UnitLifecycleState @NotNull [] LIFECYCLE_STATES = UnitLifecycleState.values();

    private @Nullable Player owner;
    private @Nullable UnitType type;
    private int typeIndex;

    private @NotNull UnitLifecycleState lifecycleState;
    private int releaseTime;

    private boolean inWorld;
    private @Nullable Unit container;

    /**
     * Creates a {@link Unit} instance for one pool slot, without owner and type at {@code (0, 0)}, not in the game
     * ({@link UnitLifecycleState#REMOVED}), with release time {@code 0}, on the map once in the game and inside no container.
     *
     * @param index the entity index in its pool, within the pool's index range, or {@code 0} for a scratch entity
     */
    public Unit(int index) {
        super(index);

        this.owner     = null;
        this.type      = null;
        this.typeIndex = TypeRegistry.NO_INDEX;

        this.lifecycleState = UnitLifecycleState.REMOVED;
        this.releaseTime    = 0;

        this.inWorld   = true;
        this.container = null;
    }

    /**
     * @return the owner, or {@code null} if no player owns the unit
     */
    public final @Nullable Player findOwner() {
        return this.owner;
    }

    /**
     * Sets the owner. Only the unit lifecycle calls this.
     *
     * @param owner the owner, or {@code null} if no player owns the unit
     */
    @ApiStatus.Internal
    public final void setOwner(@Nullable Player owner) {
        this.owner = owner;
    }

    /**
     * @return the unit type, or {@code null} before one is set
     */
    public final @Nullable UnitType findType() {
        return this.type;
    }

    /**
     * @return the index of the unit type in the game content's unit type registry, or {@link TypeRegistry#NO_INDEX} without a type
     */
    public final int getTypeIndex() {
        return this.typeIndex;
    }

    /**
     * Sets the unit type and its index. Only the unit lifecycle calls this.
     *
     * @param type      the unit type, registered in the game content, or {@code null} for none
     * @param typeIndex the index of the type in the unit type registry of the game's content, {@link TypeRegistry#NO_INDEX} for none
     */
    @ApiStatus.Internal
    public final void setType(@Nullable UnitType type, int typeIndex) {
        this.type      = type;
        this.typeIndex = typeIndex;
    }

    /**
     * @return the lifecycle state
     */
    public final @NotNull UnitLifecycleState getLifecycleState() {
        return this.lifecycleState;
    }

    /**
     * Sets the lifecycle state. Only the unit lifecycle calls this.
     *
     * @param lifecycleState the lifecycle state
     */
    @ApiStatus.Internal
    public final void setLifecycleState(@NotNull UnitLifecycleState lifecycleState) {
        this.lifecycleState = lifecycleState;
    }

    /**
     * @return the game time at which the slot of a dying unit is freed ({@link UnitLifecycleState#DYING}); {@code 0} for a unit that never died
     */
    public final int getReleaseTime() {
        return this.releaseTime;
    }

    /**
     * Sets the game time at which the slot of a dying unit is freed. Only the unit lifecycle calls this.
     *
     * @param releaseTime the game time
     */
    @ApiStatus.Internal
    public final void setReleaseTime(int releaseTime) {
        this.releaseTime = releaseTime;
    }

    /**
     * Sets whether the unit is on the map while it is in the game. Only the unit lifecycle calls this.
     *
     * @param inWorld whether the unit is on the map
     */
    @ApiStatus.Internal
    public final void setInWorld(boolean inWorld) {
        this.inWorld = inWorld;
    }

    /**
     * @return the unit this unit is inside, or {@code null} if it is on the map or left the map without a container
     */
    public final @Nullable Unit findContainer() {
        return this.container;
    }

    /**
     * Sets the unit this unit is inside. Only the unit lifecycle calls this.
     *
     * @param container the container, or {@code null} for none
     */
    @ApiStatus.Internal
    public final void setContainer(@Nullable Unit container) {
        this.container = container;
    }

    /**
     * @return {@code true} if the unit is complete ({@link UnitLifecycleState#COMPLETE}), {@code false} otherwise
     */
    public final boolean isComplete() {
        return this.lifecycleState == UnitLifecycleState.COMPLETE;
    }

    /**
     * @return {@code true} if the unit is in the game: spawned, under construction or complete; {@code false} if it is dying or removed
     */
    public final boolean isInGame() {
        return this.lifecycleState != UnitLifecycleState.DYING && this.lifecycleState != UnitLifecycleState.REMOVED;
    }

    /**
     * @return {@code true} if the unit is in the game and on the map, {@code false} if it is out of the game, inside a container or left the map
     */
    public final boolean isInWorld() {
        return this.inWorld && this.isInGame();
    }

    /**
     * Finds the last unit of the chain of containers this unit is inside: its container, that container's container and so on. Its position is
     * the place a unit off the map stands for.
     *
     * @return the outermost container, or {@code null} if the unit is inside no container
     */
    public final @Nullable Unit findOutermostContainer() {
        Unit outermost = this.container;

        if (outermost == null) {
            return null;
        }

        for (Unit next = outermost.container; next != null; next = next.container) {
            outermost = next;
        }

        return outermost;
    }


    /**
     * Mixes this part of the simulation state into the hash: the position, the owner, the type ({@link ContentType#hashOf}), the lifecycle
     * state and the release time.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        super.contributeStateHash(hash, scope);

        hash.mix(this.owner != null ? this.owner.getIndex() : -1);
        hash.mix(ContentType.hashOf(this.type));
        hash.mix(this.lifecycleState.ordinal());
        hash.mix(this.releaseTime);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is
     * written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only the fields of this entity. A subclass whose {@link #writeSnapshot} reads other state answers for that state too.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the position, the owner, the type index, the lifecycle state and the release time.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        super.writeSnapshot(writer);

        writer.writePlayer(this.owner);
        writer.writeType(this.type);
        writer.writeInt(this.lifecycleState.ordinal());
        writer.writeInt(this.releaseTime);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or names no player, type or lifecycle state of the game
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        super.readSnapshot(reader);

        this.owner     = reader.readPlayer();
        this.type      = reader.readType(UnitType.KIND);
        this.typeIndex = reader.getTypes().requireIndex(this.type);

        int state = reader.readInt();

        if (state < 0 || state >= LIFECYCLE_STATES.length) {
            throw Exceptions.newIOException("The state snapshot names the unit lifecycle state {0}.", state);
        }

        this.lifecycleState = LIFECYCLE_STATES[state];
        this.releaseTime    = reader.readInt();
    }
}
