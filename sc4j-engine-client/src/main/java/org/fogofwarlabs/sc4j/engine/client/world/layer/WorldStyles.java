package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.jetbrains.annotations.NotNull;

/**
 * Style keys of the engine world layers with the engine's default look: grey resource holders, light yellow projectile dots, a green selection, a
 * yellow rally line and marker, and green and red placement cells and outlines.
 */
public final class WorldStyles {
    /**
     * The fill of a unit that holds resources, outlined darker ({@link UnitLayer}).
     */
    public static final @NotNull StyleKey<Integer> RESOURCE_COLOR = StyleKey.of("world-resource-color", 0xB4B4A0C0);
    /**
     * The colour of a projectile dot ({@link ProjectileLayer}).
     */
    public static final @NotNull StyleKey<Integer> PROJECTILE_COLOR = StyleKey.of("world-projectile-color", 0xFFF0A0FF);
    /**
     * The colour of the outlines of the selected units and of the dragged selection box ({@link SelectionLayer}).
     */
    public static final @NotNull StyleKey<Integer> SELECTION_COLOR = StyleKey.of("world-selection-color", 0x40FF40FF);
    /**
     * The colour of a rally line and the outline of its marker ({@link RallyLayer}).
     */
    public static final @NotNull StyleKey<Integer> RALLY_COLOR = StyleKey.of("world-rally-color", 0xF0D040E0);
    /**
     * The fill of a rally marker ({@link RallyLayer}).
     */
    public static final @NotNull StyleKey<Integer> RALLY_MARKER_COLOR = StyleKey.of("world-rally-marker-color", 0xF0D04070);
    /**
     * The fill of a footprint cell the placement rules place ({@link PlacementLayer}).
     */
    public static final @NotNull StyleKey<Integer> PLACEABLE_COLOR = StyleKey.of("world-placeable-color", 0x40FF4060);
    /**
     * The fill of a footprint cell the placement rules do not place ({@link PlacementLayer}).
     */
    public static final @NotNull StyleKey<Integer> BLOCKED_COLOR = StyleKey.of("world-blocked-color", 0xFF404070);
    /**
     * The outline of a footprint whose site the placement rules take ({@link PlacementLayer}).
     */
    public static final @NotNull StyleKey<Integer> PLACEABLE_OUTLINE_COLOR = StyleKey.of("world-placeable-outline-color", 0x40FF40FF);
    /**
     * The outline of a footprint whose site the placement rules do not take ({@link PlacementLayer}).
     */
    public static final @NotNull StyleKey<Integer> BLOCKED_OUTLINE_COLOR = StyleKey.of("world-blocked-outline-color", 0xFF4040FF);

    private WorldStyles() {
    }
}
