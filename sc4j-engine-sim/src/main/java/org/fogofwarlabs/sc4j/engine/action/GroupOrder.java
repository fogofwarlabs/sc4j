package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.order.OrderResolver;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds one group order while its units take their orders ({@link PlayerActions#issueGroupOrder}): the request, the order type the group was
 * asked for, the group's target, whether the orders are queued, the units of the group and the state the game keeps for the group. The resolver
 * ({@link OrderResolver}) and the order system ({@link OrderSystem#issue(GroupOrder, Unit, OrderType)}) get it with each unit.
 * <p>
 * The state is the object the caller passed to the group order, or none; the game reads it as its own type ({@link #findState}).
 * <p>
 * The group order is valid only while it runs; reading it between group orders throws. The player actions reuse one instance, so callers must
 * not keep a reference past the call. A group order given while another one runs gets an instance of its own.
 */
public final class GroupOrder {
    private static <T> @NotNull T requireRunning(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("No group order runs.");
        }

        return value;
    }


    private @Nullable ActionRequest request;
    private @Nullable List<? extends Unit> units;

    private @Nullable OrderType orderType;
    private @Nullable OrderTarget target;
    private boolean queued;

    private @Nullable Object state;

    /**
     * Creates a {@link GroupOrder} instance that holds no group order.
     */
    GroupOrder() {
        this.request = null;
        this.units   = null;

        this.orderType = null;
        this.target    = null;
        this.queued    = false;

        this.state = null;
    }

    /**
     * @return the request of the group order
     * @throws IllegalStateException if the group order does not run
     */
    public @NotNull ActionRequest getRequest() {
        return requireRunning(this.request);
    }

    /**
     * @return the units of the group as the caller passed them, in the order they are ordered
     * @throws IllegalStateException if the group order does not run
     */
    public @NotNull List<? extends Unit> getUnits() {
        return requireRunning(this.units);
    }

    /**
     * @return the order type the group was asked for, before the resolver chose the order of each unit
     * @throws IllegalStateException if the group order does not run
     */
    public @NotNull OrderType getOrderType() {
        return requireRunning(this.orderType);
    }

    /**
     * @return what the group order is aimed at, with its operand
     * @throws IllegalStateException if the group order does not run
     */
    public @NotNull OrderTarget getTarget() {
        return requireRunning(this.target);
    }

    /**
     * @return {@code true} if the orders are appended after each unit's orders instead of replacing them, {@code false} otherwise
     * @throws IllegalStateException if the group order does not run
     */
    public boolean isQueued() {
        requireRunning(this.request);

        return this.queued;
    }

    /**
     * Finds the state the game keeps for the group as a type.
     *
     * @param <S>  the state type
     * @param type the type the game reads its state as
     * @return the state, or {@code null} if the group order has none or it is not of the type
     * @throws IllegalStateException if the group order does not run
     */
    public <S> @Nullable S findState(@NotNull Class<S> type) {
        requireRunning(this.request);

        return type.isInstance(this.state) ? type.cast(this.state) : null;
    }

    /**
     * Returns the state the game keeps for the group as a type.
     *
     * @param <S>  the state type
     * @param type the type the game reads its state as
     * @return the state
     * @throws IllegalStateException if the group order does not run or has no state of the type
     */
    public <S> @NotNull S requireState(@NotNull Class<S> type) {
        S found = this.findState(type);

        if (found == null) {
            throw Exceptions.newIllegalStateException("The group order has no state of the type {0}.", type.getName());
        }

        return found;
    }


    /**
     * @return {@code true} if a group order runs, {@code false} otherwise
     */
    boolean isRunning() {
        return this.request != null;
    }

    /**
     * Fills the group order when it starts.
     *
     * @param request   the request of the group order
     * @param units     the units of the group, in the order they are ordered
     * @param orderType the order type the group was asked for
     * @param target    what the group order is aimed at, with its operand
     * @param queued    whether the orders are appended after each unit's orders instead of replacing them
     * @param state     the state the game keeps for the group, or {@code null} for none
     */
    void start(@NotNull ActionRequest request, @NotNull List<? extends Unit> units,
               @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued,
               @Nullable Object state) {
        this.request = request;
        this.units   = units;

        this.orderType = orderType;
        this.target    = target;
        this.queued    = queued;

        this.state = state;
    }

    /**
     * Empties the group order when it ends.
     */
    void finish() {
        this.request = null;
        this.units   = null;

        this.orderType = null;
        this.target    = null;
        this.queued    = false;

        this.state = null;
    }
}
