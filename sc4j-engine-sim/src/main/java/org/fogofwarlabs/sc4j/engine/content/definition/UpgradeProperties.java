package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ValueProperty;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCurve;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the upgrade types ({@link UpgradeType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 * What a level of an upgrade changes is a stat modifier, not a property of the upgrade.
 */
public final class UpgradeProperties {
    /**
     * The faction that researches the upgrade; none by default.
     */
    public static final @NotNull ReferenceProperty<Faction> FACTION = new ReferenceProperty<>("faction", Faction.KIND);
    /**
     * The cost of each level, a curve per resource kind the game may change; nothing by default.
     */
    public static final @NotNull ValueProperty<LevelCost> COST = new ValueProperty<>("cost", LevelCost.NONE, LevelCost::readJson, LevelCost.CODEC);
    /**
     * The research time of each level in ticks, a curve the game may change; {@code 0} by default.
     */
    public static final @NotNull ValueProperty<LevelCurve> TIME = new ValueProperty<>("time", LevelCurve.ZERO, LevelCurve::readJson, LevelCurve.CODEC);
    /**
     * The default maximum level, the initial maximum level of every player.
     */
    public static final @NotNull IntProperty MAXIMUM_LEVEL = new IntProperty("maximumLevel");

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(FACTION, COST, TIME, MAXIMUM_LEVEL);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private UpgradeProperties() {
    }
}
