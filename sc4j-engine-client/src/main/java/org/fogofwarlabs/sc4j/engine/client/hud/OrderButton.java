package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes the command card button of one order type for a {@link StandardCommandCardSource}: the order, the order of a target point without
 * a unit if it differs (an attack button orders attack-move there), its label and {@link Hotkey}, whether it waits for a target, and which units show
 * it: every unit the game's rules let take the order now or later, narrowed by a tag the unit needs (for example gathering for workers) and a
 * tag the unit must not have (for example moving for structures).
 */
public final class OrderButton {
    private final @NotNull OrderType orderType;
    private final @Nullable OrderType pointOrderType;

    private final @NotNull String label;
    private final @Nullable Hotkey hotkey;
    private final boolean targeted;

    private final @Nullable UnitTag requiredTag;
    private final @Nullable UnitTag excludedTag;

    /**
     * Creates an {@link OrderButton} instance with the same order for every target, shown for every unit that may take the order.
     *
     * @param orderType the order type
     * @param label     the shown label
     * @param hotkey    the hotkey, or {@code null} for none
     * @param targeted  whether the order waits for a target the player points at
     */
    public OrderButton(@NotNull OrderType orderType, @NotNull String label, @Nullable Hotkey hotkey, boolean targeted) {
        this(orderType, null, label, hotkey, targeted, null, null);
    }

    /**
     * Creates an {@link OrderButton} instance.
     *
     * @param orderType      the order type
     * @param pointOrderType the order type of a target point without a unit, or {@code null} for the order type
     * @param label          the shown label
     * @param hotkey         the hotkey, or {@code null} for none
     * @param targeted       whether the order waits for a target the player points at
     * @param requiredTag    the tag a selected unit needs to show the button, or {@code null} for none
     * @param excludedTag    the tag a selected unit must not have to show the button, or {@code null} for none
     */
    public OrderButton(@NotNull OrderType orderType, @Nullable OrderType pointOrderType,
                       @NotNull String label, @Nullable Hotkey hotkey, boolean targeted,
                       @Nullable UnitTag requiredTag, @Nullable UnitTag excludedTag) {
        this.orderType      = orderType;
        this.pointOrderType = pointOrderType;

        this.label    = label;
        this.hotkey   = hotkey;
        this.targeted = targeted;

        this.requiredTag = requiredTag;
        this.excludedTag = excludedTag;
    }

    /**
     * @return the order type
     */
    public @NotNull OrderType getOrderType() {
        return this.orderType;
    }

    /**
     * @return the order type of a target point without a unit, or {@code null} if it is the order type
     */
    public @Nullable OrderType getPointOrderType() {
        return this.pointOrderType;
    }

    /**
     * @return the shown label
     */
    public @NotNull String getLabel() {
        return this.label;
    }

    /**
     * @return the hotkey, or {@code null} for none
     */
    public @Nullable Hotkey getHotkey() {
        return this.hotkey;
    }

    /**
     * @return {@code true} if the order waits for a target the player points at, {@code false} otherwise
     */
    public boolean isTargeted() {
        return this.targeted;
    }

    /**
     * @return the tag a selected unit needs to show the button, or {@code null} for none
     */
    public @Nullable UnitTag getRequiredTag() {
        return this.requiredTag;
    }

    /**
     * @return the tag a selected unit must not have to show the button, or {@code null} for none
     */
    public @Nullable UnitTag getExcludedTag() {
        return this.excludedTag;
    }
}
