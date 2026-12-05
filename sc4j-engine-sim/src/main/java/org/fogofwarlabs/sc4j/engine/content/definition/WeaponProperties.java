package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.*;
import org.fogofwarlabs.sc4j.engine.content.type.DamageKind;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the weapon types ({@link WeaponType#KIND}), which every content registers in the order of
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 * What an upgrade adds to a weapon is a stat modifier ({@code Stat.WEAPON_DAMAGE}), not a property of the weapon.
 */
public final class WeaponProperties {
    /**
     * The damage of one hit.
     */
    public static final @NotNull IntProperty DAMAGE = new IntProperty("damage");
    /**
     * The number of times one hit applies the damage; {@code 1} by default.
     */
    public static final @NotNull IntProperty DAMAGE_FACTOR = new IntProperty("damageFactor", 1);
    /**
     * The damage kind; none by default.
     */
    public static final @NotNull ReferenceProperty<DamageKind> DAMAGE_KIND = new ReferenceProperty<>("damageKind", DamageKind.KIND);
    /**
     * The ticks between two attacks.
     */
    public static final @NotNull IntProperty COOLDOWN = new IntProperty("cooldown");
    /**
     * The minimum range, in world units.
     */
    public static final @NotNull IntProperty MINIMUM_RANGE = new IntProperty("minimumRange");
    /**
     * The maximum range, in world units.
     */
    public static final @NotNull IntProperty MAXIMUM_RANGE = new IntProperty("maximumRange");
    /**
     * The units the weapon may hit, a filter the game may change; every unit by default.
     */
    public static final @NotNull ValueProperty<TargetFilter> TARGETS = new ValueProperty<>("targets", TargetFilter.ANY, TargetFilter::readJson,
                                                                                           TargetFilter.CODEC);
    /**
     * The motion profile of the projectile; none for a weapon that hits at once.
     */
    public static final @NotNull ReferenceProperty<MotionProfile> PROJECTILE = new ReferenceProperty<>("projectile", MotionProfile.KIND);
    /**
     * Whether the projectile follows its target; {@code true} by default.
     */
    public static final @NotNull BooleanProperty HOMING = new BooleanProperty("homing", true);
    /**
     * The splash around the point of a hit, a profile the game may change; none by default.
     */
    public static final @NotNull ValueProperty<SplashProfile> SPLASH = new ValueProperty<>("splash", SplashProfile.NONE, SplashProfile::readJson,
                                                                                           SplashProfile.CODEC);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(DAMAGE, DAMAGE_FACTOR, DAMAGE_KIND, COOLDOWN, MINIMUM_RANGE,
                                                                                      MAXIMUM_RANGE, TARGETS, PROJECTILE, HOMING, SPLASH);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private WeaponProperties() {
    }
}
