package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds what a group action did with each unit of the group ({@link PlayerActions#issueGroupOrder}): the units in the order of the group, the
 * order each one was resolved to and the verdict each one got. The caller keeps one instance and passes it to every group action; the action
 * clears it first, so an instance allocates only when a group is larger than every group before it.
 */
public final class GroupVerdicts {
    /**
     * The number of entries an instance holds room for when it is created.
     */
    private static final int INITIAL_CAPACITY = 12;

    private @Nullable Unit @NotNull [] units;
    private @Nullable OrderType @NotNull [] orderTypes;
    private @Nullable ActionVerdict @NotNull [] verdicts;

    private int count;
    private int allowedCount;

    /**
     * Creates an empty {@link GroupVerdicts} instance.
     */
    public GroupVerdicts() {
        this.units      = new Unit[INITIAL_CAPACITY];
        this.orderTypes = new OrderType[INITIAL_CAPACITY];
        this.verdicts   = new ActionVerdict[INITIAL_CAPACITY];

        this.count        = 0;
        this.allowedCount = 0;
    }

    /**
     * @return the number of units of the last group action
     */
    public int getCount() {
        return this.count;
    }

    /**
     * @return the number of units of the last group action whose verdict is {@link ActionVerdict#ALLOWED}
     */
    public int getAllowedCount() {
        return this.allowedCount;
    }

    /**
     * Returns a unit of the last group action.
     *
     * @param index the position of the unit in the group, {@code 0} up to {@link #getCount()} exclusive
     * @return the unit
     * @throws IndexOutOfBoundsException if the position is outside the group
     */
    public @NotNull Unit getUnit(int index) {
        Unit unit = this.units[this.checkIndex(index)];

        if (unit == null) {
            throw Exceptions.newIllegalStateException("The group entry {0} is not held.", index);
        }

        return unit;
    }

    /**
     * Returns the order a unit of the last group action was resolved to.
     *
     * @param index the position of the unit in the group, {@code 0} up to {@link #getCount()} exclusive
     * @return the order type, or {@code null} if the unit had no order for the request
     * @throws IndexOutOfBoundsException if the position is outside the group
     */
    public @Nullable OrderType findOrderType(int index) {
        return this.orderTypes[this.checkIndex(index)];
    }

    /**
     * Returns the verdict a unit of the last group action got.
     *
     * @param index the position of the unit in the group, {@code 0} up to {@link #getCount()} exclusive
     * @return the verdict: {@link ActionVerdict#ALLOWED} if the unit took the order (or would take it, for a preview), else why not
     * @throws IndexOutOfBoundsException if the position is outside the group
     */
    public @NotNull ActionVerdict getVerdict(int index) {
        ActionVerdict verdict = this.verdicts[this.checkIndex(index)];

        if (verdict == null) {
            throw Exceptions.newIllegalStateException("The group entry {0} is not held.", index);
        }

        return verdict;
    }


    /**
     * Drops every entry, so the instance holds no unit.
     */
    public void clear() {
        Arrays.fill(this.units, 0, this.count, null);
        Arrays.fill(this.orderTypes, 0, this.count, null);
        Arrays.fill(this.verdicts, 0, this.count, null);

        this.count        = 0;
        this.allowedCount = 0;
    }

    /**
     * Appends the entry of one unit of the group.
     *
     * @param unit      the unit
     * @param orderType the order type the unit was resolved to, or {@code null} for none
     * @param verdict   the verdict the unit got
     */
    void add(@NotNull Unit unit, @Nullable OrderType orderType, @NotNull ActionVerdict verdict) {
        if (this.count == this.units.length) {
            int capacity = this.count * 2;

            this.units      = Arrays.copyOf(this.units, capacity);
            this.orderTypes = Arrays.copyOf(this.orderTypes, capacity);
            this.verdicts   = Arrays.copyOf(this.verdicts, capacity);
        }

        this.units[this.count]      = unit;
        this.orderTypes[this.count] = orderType;
        this.verdicts[this.count]   = verdict;
        this.count++;

        if (verdict.isAllowed()) {
            this.allowedCount++;
        }
    }

    private int checkIndex(int index) {
        if (index < 0 || index >= this.count) {
            throw Exceptions.newIndexOutOfBoundsException("No group entry {0} of {1}.", index, this.count);
        }

        return index;
    }
}
