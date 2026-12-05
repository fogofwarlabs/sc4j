package org.fogofwarlabs.sc4j.engine.entity;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the position of an entity that is on the map, in world units: the units and the projectiles. Everything a system keeps about how the entity
 * moves is in the columns the system declares for the entity's kind (the motion state of the movement and projectile systems,
 * {@link org.fogofwarlabs.sc4j.engine.movement.MotionState}).
 */
public abstract class PositionedEntity extends Entity {
    private int positionX;
    private int positionY;

    /**
     * Creates a {@link PositionedEntity} instance for one pool slot at {@code (0, 0)}.
     *
     * @param index the entity index in its pool, from the pool's index base up to the base plus the capacity minus one, or {@code 0} for a scratch entity
     */
    protected PositionedEntity(int index) {
        super(index);

        this.positionX = 0;
        this.positionY = 0;
    }

    /**
     * @return the x coordinate in world units
     */
    public final int getPositionX() {
        return this.positionX;
    }

    /**
     * @return the y coordinate in world units
     */
    public final int getPositionY() {
        return this.positionY;
    }

    /**
     * Sets the position. The system that owns the entity's motion calls it: a unit in the game is put elsewhere with
     * {@link org.fogofwarlabs.sc4j.engine.movement.MovementSystem#place}, which keeps its spatial index entry and exact position with it.
     *
     * @param positionX the x coordinate in world units
     * @param positionY the y coordinate in world units
     */
    @ApiStatus.Internal
    public final void setPosition(int positionX, int positionY) {
        this.positionX = positionX;
        this.positionY = positionY;
    }


    /**
     * Mixes this part of the simulation state into the hash: the position.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        hash.mix(this.positionX);
        hash.mix(this.positionY);
    }

    /**
     * Writes this part of the simulation state: the position.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.positionX);
        writer.writeInt(this.positionY);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.positionX = reader.readInt();
        this.positionY = reader.readInt();
    }
}
