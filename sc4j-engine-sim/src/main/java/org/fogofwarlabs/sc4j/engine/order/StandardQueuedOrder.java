package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds one order of a unit's queue in the pool of queued orders of the {@link StandardOrderSystem}: its type, its target point and the pool slots
 * of its neighbours in the queue. The target unit and the operand are columns of the pool. Only the order system links queued orders; readers get
 * them as {@link QueuedOrder}s ({@link StandardOrderSystem#getQueuedOrders}).
 */
final class StandardQueuedOrder extends Entity implements QueuedOrder {
    /**
     * The pool slot index of no queued order.
     */
    static final int NONE = 0;

    private final @NotNull StandardOrderSystem orders;

    private @Nullable OrderType type;
    private int targetX;
    private int targetY;

    private int previous;
    private int next;

    /**
     * Creates a {@link StandardQueuedOrder} instance for one pool slot, without type, targeted at {@code (0, 0)}, not linked.
     *
     * @param index  the pool slot index, {@code 1} up to the pool capacity
     * @param orders the order system whose pool holds the order
     */
    StandardQueuedOrder(int index, @NotNull StandardOrderSystem orders) {
        super(index);

        this.orders = orders;

        this.type    = null;
        this.targetX = 0;
        this.targetY = 0;

        this.previous = NONE;
        this.next     = NONE;
    }

    /**
     * @return the order type
     * @throws IllegalStateException if the order is not in a queue
     */
    @Override
    public @NotNull OrderType getType() {
        OrderType queued = this.type;

        if (queued == null) {
            throw Exceptions.newIllegalStateException("The queued order {0} is not in a queue.", this.getIndex());
        }

        return queued;
    }

    /**
     * @return the x coordinate of the target point
     */
    @Override
    public int getTargetX() {
        return this.targetX;
    }

    /**
     * @return the y coordinate of the target point
     */
    @Override
    public int getTargetY() {
        return this.targetY;
    }

    /**
     * @return the target unit, or {@code null} for a point target or a removed target unit
     */
    @Override
    public @Nullable Unit findTargetUnit() {
        return this.orders.findQueuedTargetUnit(this);
    }

    /**
     * @return the content operand of the order, or {@code null} if it has none
     */
    @Override
    public @Nullable ContentType findOperand() {
        return this.orders.findQueuedOperand(this);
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
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mix(ContentType.hashOf(this.type));
        hash.mix(this.targetX);
        hash.mix(this.targetY);
        hash.mix(this.previous);
        hash.mix(this.next);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or
     * getter reads, and writes the same values on any thread. It never runs while the game runs a tick or while the same part writes its state for
     * another capture. A part made of other contributors answers for them too
     * ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is
     * written alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only the fields of this entity.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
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
