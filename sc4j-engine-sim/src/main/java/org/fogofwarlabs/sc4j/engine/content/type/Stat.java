package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Identifies one value that {@link org.fogofwarlabs.sc4j.engine.rules.modifier.StatModifier}s change: the effective value a system computes from a
 * table value for a subject, such as the armor of a unit type or the damage of a weapon type. The subject kind names the kind of the types the
 * stat is computed for; a modifier of the stat receives the subject in its query ({@link org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery}).
 * Every content registers the engine stats first, in the order of {@link #getEngineStats()}; a mod registers its own stats after them, in code.
 *
 * @param <S> the subject identity type
 */
public final class Stat<S extends ContentType> extends ContentType {
    /**
     * The kind of the stats; data files cannot declare stats, since a stat names the kind of its subject.
     */
    public static final @NotNull ContentKind<Stat<?>> KIND = new ContentKind<>("stats");

    /**
     * The maximum hit points of a unit type.
     */
    public static final @NotNull Stat<UnitType> HIT_POINTS = new Stat<>(ContentId.of(ContentId.ENGINE_NAMESPACE, "hit-points"), UnitType.KIND);
    /**
     * The armor of a unit type.
     */
    public static final @NotNull Stat<UnitType> ARMOR = new Stat<>(ContentId.of(ContentId.ENGINE_NAMESPACE, "armor"), UnitType.KIND);
    /**
     * The sight range of a unit type.
     */
    public static final @NotNull Stat<UnitType> SIGHT_RANGE = new Stat<>(ContentId.of(ContentId.ENGINE_NAMESPACE, "sight-range"), UnitType.KIND);
    /**
     * The top speed of a unit type.
     */
    public static final @NotNull Stat<UnitType> TOP_SPEED = new Stat<>(ContentId.of(ContentId.ENGINE_NAMESPACE, "top-speed"), UnitType.KIND);
    /**
     * The acceleration of a unit type.
     */
    public static final @NotNull Stat<UnitType> ACCELERATION = new Stat<>(ContentId.of(ContentId.ENGINE_NAMESPACE, "acceleration"), UnitType.KIND);
    /**
     * The damage of one hit of a weapon type.
     */
    public static final @NotNull Stat<WeaponType> WEAPON_DAMAGE = new Stat<>(ContentId.of(ContentId.ENGINE_NAMESPACE, "weapon-damage"),
                                                                             WeaponType.KIND);
    /**
     * The ticks between two attacks with a weapon type.
     */
    public static final @NotNull Stat<WeaponType> WEAPON_COOLDOWN = new Stat<>(ContentId.of(ContentId.ENGINE_NAMESPACE, "weapon-cooldown"),
                                                                               WeaponType.KIND);
    /**
     * The maximum range of a weapon type.
     */
    public static final @NotNull Stat<WeaponType> WEAPON_RANGE = new Stat<>(ContentId.of(ContentId.ENGINE_NAMESPACE, "weapon-range"),
                                                                            WeaponType.KIND);
    /**
     * The range within which a unit type acquires targets on its own.
     */
    public static final @NotNull Stat<UnitType> TARGET_ACQUISITION_RANGE = new Stat<>(
            ContentId.of(ContentId.ENGINE_NAMESPACE, "target-acquisition-range"), UnitType.KIND
    );

    private static final @NotNull List<@NotNull Stat<?>> ENGINE_STATS = List.of(
            HIT_POINTS, ARMOR, SIGHT_RANGE, TOP_SPEED, ACCELERATION,
            WEAPON_DAMAGE, WEAPON_COOLDOWN, WEAPON_RANGE, TARGET_ACQUISITION_RANGE
    );

    /**
     * @return the engine stats in the order every content registers them, so they have the same index in every content
     */
    public static @NotNull List<@NotNull Stat<?>> getEngineStats() {
        return ENGINE_STATS;
    }


    private final @NotNull ContentKind<S> subjectKind;

    /**
     * Creates a {@link Stat} instance, for a stat of a mod.
     *
     * @param id          the content id
     * @param subjectKind the kind of the types the stat is computed for
     */
    public Stat(@NotNull ContentId id, @NotNull ContentKind<S> subjectKind) {
        super(id);

        this.subjectKind = subjectKind;
    }

    /**
     * @return the kind of the types the stat is computed for
     */
    public @NotNull ContentKind<S> getSubjectKind() {
        return this.subjectKind;
    }


    /**
     * @return the kind of the stats, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<Stat<?>> getKind() {
        return KIND;
    }
}
