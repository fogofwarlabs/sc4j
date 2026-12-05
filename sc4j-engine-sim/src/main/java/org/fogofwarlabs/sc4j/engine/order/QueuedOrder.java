package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds one order of a unit's queue in the pool of queued orders of the {@link StandardOrderSystem}: its type, its target point and the slots of
 * its neighbours in the queue. The target unit and the operand are columns of the pool. Only the order system reads and links queued orders.
 */
final class QueuedOrder extends Entity {
    /**
     * The slot index of no queued order.
     */
    static final int NONE = 0;

    private @Nullable OrderType type;
    private int targetX;
    private int targetY;

    private int previous;
    private int next;

    /**
     * Creates a {@link QueuedOrder} instance for one pool slot, without type, targeted at {@code (0, 0)}, not linked.
     *
     * @param index the slot index, {@code 1} up to the pool capacity
     */
    QueuedOrder(int index) {
        super(index);

        this.type    = null;
        this.targetX = 0;
        this.targetY = 0;

        this.previous = NONE;
        this.next     = NONE;
    }

    @Nullable OrderType getType() {
        return this.type;
    }

    int getTargetX() {
        return this.targetX;
    }

    int getTargetY() {
        return this.targetY;
    }

    int getPrevious() {
        return this.previous;
    }

    void setPrevious(int previous) {
        this.previous = previous;
    }

    int getNext() {
        return this.next;
    }

    void setNext(int next) {
        this.next = next;
    }


    /**
     * Sets the order and unlinks it.
     *
     * @param type    the order type, or {@code null} for none
     * @param targetX the horizontal map position of the target
     * @param targetY the vertical map position of the target
     */
    void set(@Nullable OrderType type, int targetX, int targetY) {
        this.type    = type;
        this.targetX = targetX;
        this.targetY = targetY;

        this.previous = NONE;
        this.next     = NONE;
    }

    /**
     * Mixes this part of the simulation state into the hash: the type ({@link ContentType#hashOf}), the target point and the neighbour slots.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        hash.mix(ContentType.hashOf(this.type));
        hash.mix(this.targetX);
        hash.mix(this.targetY);
        hash.mix(this.previous);
        hash.mix(this.next);
    }

    /**
     * Writes this part of the simulation state: the type index, the target point and the neighbour slots.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeType(this.type);
        writer.writeInt(this.targetX);
        writer.writeInt(this.targetY);
        writer.writeInt(this.previous);
        writer.writeInt(this.next);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or names no order type of the game
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.type     = reader.readType(OrderType.KIND);
        this.targetX  = reader.readInt();
        this.targetY  = reader.readInt();
        this.previous = reader.readInt();
        this.next     = reader.readInt();
    }
}
