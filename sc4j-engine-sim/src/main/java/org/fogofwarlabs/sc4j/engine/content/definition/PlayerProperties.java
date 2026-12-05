package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the engine per-player properties: what each player has of the unit types, the upgrade types and the tech types. Every content
 * registers them for their kinds; requirements and modifiers read them, and the mod's systems, map settings, triggers and saved games write
 * them. A new game starts every player at the default of each property, and the maximum upgrade level at the
 * {@link UpgradeProperties#MAXIMUM_LEVEL} of the upgrade type.
 */
public final class PlayerProperties {
    /**
     * Whether the player may make a unit type; {@code true} by default.
     */
    public static final @NotNull BooleanProperty UNIT_AVAILABLE = new BooleanProperty("available", true);
    /**
     * The number of units of a type the player has, complete or not.
     */
    public static final @NotNull IntProperty UNIT_COUNT = new IntProperty("count");
    /**
     * The number of completed units of a type the player has.
     */
    public static final @NotNull IntProperty COMPLETED_UNIT_COUNT = new IntProperty("completedCount");

    /**
     * The level of an upgrade the player has.
     */
    public static final @NotNull IntProperty UPGRADE_LEVEL = new IntProperty("level");
    /**
     * The highest level of an upgrade the player may research.
     */
    public static final @NotNull IntProperty MAXIMUM_UPGRADE_LEVEL = new IntProperty("maximumLevel");

    /**
     * Whether the player has researched a tech.
     */
    public static final @NotNull BooleanProperty TECH_RESEARCHED = new BooleanProperty("researched", false);
    /**
     * Whether the player may research a tech; {@code true} by default.
     */
    public static final @NotNull BooleanProperty TECH_AVAILABLE = new BooleanProperty("available", true);

    private PlayerProperties() {
    }
}
