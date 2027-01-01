package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes the command button of one order type for a {@link StandardCommandCardSource}: the order, the order for a target point without a unit,
 * the label and {@link Hotkey}, whether it waits for a target, and the tags and the filter that select the units showing it. A unit shows the
 * button if the game's rules let it take the order now or later, it has the required tag, it lacks the excluded tag and the filter accepts it.
 */
public final class OrderButton {
    private final @NotNull OrderType orderType;
    private final @Nullable OrderType pointOrderType;

    private final @NotNull String label;
    private final @Nullable Hotkey hotkey;
    private final boolean targeted;

    private final @Nullable UnitTag requiredTag;
    private final @Nullable UnitTag excludedTag;
    private final @NotNull UnitFilter filter;

    /**
     * Creates an {@link OrderButton} instance with the same order for every target and no tag filter.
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
     * Creates an {@link OrderButton} instance that every unit with fitting tags may show.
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
        this(orderType, pointOrderType, label, hotkey, targeted, requiredTag, excludedTag, UnitFilter.ANY);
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
     * @param filter         accepts the selected units that may show the button, for example {@link UnitFilter#ANY}
     */
    public OrderButton(@NotNull OrderType orderType, @Nullable OrderType pointOrderType,
                       @NotNull String label, @Nullable Hotkey hotkey, boolean targeted,
                       @Nullable UnitTag requiredTag, @Nullable UnitTag excludedTag, @NotNull UnitFilter filter) {
        this.orderType      = orderType;
        this.pointOrderType = pointOrderType;

        this.label    = label;
        this.hotkey   = hotkey;
        this.targeted = targeted;

        this.requiredTag = requiredTag;
        this.excludedTag = excludedTag;
        this.filter      = filter;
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
    public @Nullable OrderType findPointOrderType() {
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
    public @Nullable Hotkey findHotkey() {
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
    public @Nullable UnitTag findRequiredTag() {
        return this.requiredTag;
    }

    /**
     * @return the tag a selected unit must not have to show the button, or {@code null} for none
     */
    public @Nullable UnitTag findExcludedTag() {
        return this.excludedTag;
    }

    /**
     * @return the filter that accepts the selected units that may show the button
     */
    public @NotNull UnitFilter getFilter() {
        return this.filter;
    }
}
