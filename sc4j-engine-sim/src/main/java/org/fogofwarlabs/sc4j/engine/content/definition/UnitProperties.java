package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.ability.AbilitySystem;
import org.fogofwarlabs.sc4j.engine.ability.EnergySystem;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.property.*;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.production.Transformation;
import org.fogofwarlabs.sc4j.engine.production.TransformationSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Declares the engine properties of the unit types ({@link UnitType#KIND}), which every content registers in the order of
 * {@link #getProperties()}.
 */
public final class UnitProperties {
    /**
     * The faction the unit type belongs to; none by default.
     */
    public static final @NotNull ReferenceProperty<Faction> FACTION = new ReferenceProperty<>("faction", Faction.KIND);
    /**
     * The motion profile that moves the unit; none by default.
     */
    public static final @NotNull ReferenceProperty<MotionProfile> MOTION_PROFILE = new ReferenceProperty<>("motionProfile", MotionProfile.KIND);
    /**
     * The movement layer the unit moves on; {@link MovementLayer#GROUND} by default.
     */
    public static final @NotNull ReferenceProperty<MovementLayer> MOVEMENT_LAYER = new ReferenceProperty<>("movementLayer", MovementLayer.KIND,
                                                                                                           MovementLayer.GROUND);
    /**
     * The maximum hit points.
     */
    public static final @NotNull IntProperty HIT_POINTS = new IntProperty("hitPoints");
    /**
     * The base armor.
     */
    public static final @NotNull IntProperty ARMOR = new IntProperty("armor");
    /**
     * The sight range, in world units.
     */
    public static final @NotNull IntProperty SIGHT_RANGE = new IntProperty("sightRange");
    /**
     * The value of {@link #DETECTION_RANGE} of a detector that detects within its sight range.
     */
    public static final int DETECTION_WITHIN_SIGHT = -1;
    /**
     * The range in which a detector of the type detects concealed units, in world units, a constant; {@link #DETECTION_WITHIN_SIGHT} by
     * default, the unit's sight range.
     */
    public static final @NotNull ConstantProperty<Integer> DETECTION_RANGE = new ConstantProperty<>("detectionRange", DETECTION_WITHIN_SIGHT,
                                                                                                    UnitProperties::readRange);
    /**
     * The range in which the unit picks targets by itself, in world units.
     */
    public static final @NotNull IntProperty TARGET_ACQUISITION_RANGE = new IntProperty("targetAcquisitionRange");
    /**
     * The weapons the unit fires, a list of mounts the game may change; none by default.
     */
    public static final @NotNull ValueProperty<List<WeaponMount>> WEAPONS = new ValueProperty<>("weapons", List.of(), WeaponMount::readList,
                                                                                                WeaponMount.LIST_CODEC);
    /**
     * The cost of one unit.
     */
    public static final @NotNull CostProperty COST = new CostProperty("cost");
    /**
     * The build time in ticks.
     */
    public static final @NotNull IntProperty BUILD_TIME = new IntProperty("buildTime");
    /**
     * The capacity of each capacity kind the unit provides to its owner once completed.
     */
    public static final @NotNull AmountsProperty<CapacityKind> CAPACITY_PROVIDED = new AmountsProperty<>("capacityProvided", CapacityKind.KIND);
    /**
     * The capacity of each capacity kind the unit uses from the time it is queued.
     */
    public static final @NotNull AmountsProperty<CapacityKind> CAPACITY_USED = new AmountsProperty<>("capacityUsed", CapacityKind.KIND);
    /**
     * The cells the unit stands on when it is placed on the grid; none by default.
     */
    public static final @NotNull FootprintProperty FOOTPRINT = new FootprintProperty("footprint");
    /**
     * The space the unit takes around its position, in world units; its position alone by default.
     */
    public static final @NotNull CollisionShapeProperty COLLISION = new CollisionShapeProperty("collision");
    /**
     * The tags; none by default.
     */
    public static final @NotNull TypeSetProperty<UnitTag> TAGS = new TypeSetProperty<>("tags", UnitTag.KIND);
    /**
     * The order a unit of the type idles with: the order it starts with once completed and returns to once its orders are done; none by default.
     */
    public static final @NotNull ReferenceProperty<OrderType> IDLE_ORDER = new ReferenceProperty<>("idleOrder", OrderType.KIND);
    /**
     * The amount of each resource kind a worker of the type carries from one gathering trip, replacing the amount of the resource kind;
     * {@code 0} for a kind keeps the amount of the kind.
     */
    public static final @NotNull AmountsProperty<ResourceKind> GATHER_AMOUNTS = new AmountsProperty<>("gatherAmounts", ResourceKind.KIND);
    /**
     * The resource kinds a resource depot of the type accepts; none accepts every kind.
     */
    public static final @NotNull TypeSetProperty<ResourceKind> ACCEPTED_RESOURCES = new TypeSetProperty<>("acceptedResources", ResourceKind.KIND);
    /**
     * The visual a unit of the type shows; none by default, a unit without picture.
     */
    public static final @NotNull ReferenceProperty<VisualType> VISUAL = new ReferenceProperty<>("visual", VisualType.KIND);
    /**
     * The ticks a unit of the type that died stays dying, playing its death, before its pool slot is freed; {@code 0} by default, freed at once.
     */
    public static final @NotNull IntProperty DYING_TIME = new IntProperty("dyingTime");
    /**
     * The unit types a unit of the type trains in its production queue, a constant list; none by default
     * ({@link PlayerActions#getTrainingOffers}).
     */
    public static final @NotNull ReferenceListProperty<UnitType> TRAINS = new ReferenceListProperty<>("trains", UnitType.KIND);
    /**
     * The building types a worker of the type constructs, a constant list; none by default.
     */
    public static final @NotNull ReferenceListProperty<UnitType> BUILDS = new ReferenceListProperty<>("builds", UnitType.KIND);
    /**
     * The techs a unit of the type researches, a constant list; none by default.
     */
    public static final @NotNull ReferenceListProperty<TechType> RESEARCHES = new ReferenceListProperty<>("researches", TechType.KIND);
    /**
     * The upgrades a unit of the type researches the levels of, a constant list; none by default.
     */
    public static final @NotNull ReferenceListProperty<UpgradeType> UPGRADES = new ReferenceListProperty<>("upgrades", UpgradeType.KIND);
    /**
     * The space a container of the type has for passengers, a constant; {@code 0} by default, a unit that carries no units
     * ({@link Stat#CARGO_CAPACITY}).
     */
    public static final @NotNull ConstantProperty<Integer> CARGO_CAPACITY = new ConstantProperty<>("cargoCapacity", 0, UnitProperties::readAmount);
    /**
     * The space a unit of the type takes in a container, a constant; {@code 0} by default, a unit that boards no container
     * ({@link Stat#CARGO_SIZE}).
     */
    public static final @NotNull ConstantProperty<Integer> CARGO_SIZE = new ConstantProperty<>("cargoSize", 0, UnitProperties::readAmount);
    /**
     * The abilities of a unit of the type, each an order type ({@link AbilitySystem}), a constant list; none by default.
     */
    public static final @NotNull ReferenceListProperty<OrderType> ABILITIES = new ReferenceListProperty<>("abilities", OrderType.KIND);
    /**
     * The maximum energy of a unit of the type in whole points ({@link EnergySystem}), a constant; {@code 0} by default, a unit without energy.
     */
    public static final @NotNull ConstantProperty<Integer> MAXIMUM_ENERGY = new ConstantProperty<>("maximumEnergy", 0, UnitProperties::readAmount);
    /**
     * The energy a unit of the type has when it is spawned, in whole points, a constant; {@code 0} by default.
     */
    public static final @NotNull ConstantProperty<Integer> START_ENERGY = new ConstantProperty<>("startEnergy", 0, UnitProperties::readAmount);
    /**
     * The energy a complete unit of the type gains per tick in the engine's fixed-point format, a constant; {@code 0} by default.
     */
    public static final @NotNull ConstantProperty<Integer> ENERGY_REGENERATION = new ConstantProperty<>("energyRegeneration", 0,
                                                                                                        UnitProperties::readAmount);
    /**
     * The transformations a unit of the type starts in place, a constant list; none by default ({@link PlayerActions#getTransformationOffers},
     * {@link TransformationSystem}).
     */
    public static final @NotNull ConstantProperty<List<Transformation>> TRANSFORMATIONS = new ConstantProperty<>("transformations", List.of(),
                                                                                                                 Transformation::readList);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(FACTION, MOTION_PROFILE, MOVEMENT_LAYER, HIT_POINTS, ARMOR,
                                                                                      SIGHT_RANGE, TARGET_ACQUISITION_RANGE, WEAPONS, COST,
                                                                                      BUILD_TIME, CAPACITY_PROVIDED, CAPACITY_USED, FOOTPRINT,
                                                                                      COLLISION, TAGS, IDLE_ORDER, GATHER_AMOUNTS, ACCEPTED_RESOURCES,
                                                                                      VISUAL, DYING_TIME, TRAINS, BUILDS, RESEARCHES, UPGRADES,
                                                                                      DETECTION_RANGE, CARGO_CAPACITY, CARGO_SIZE, ABILITIES,
                                                                                      MAXIMUM_ENERGY, START_ENERGY, ENERGY_REGENERATION,
                                                                                      TRANSFORMATIONS);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    /**
     * Reads an amount: a JSON integer, at least {@code 0}.
     *
     * @param value    the JSON value
     * @param location where the value is, for error messages
     * @param context  the reading context
     * @return the amount
     * @throws IOException if the value is not an integer or is negative
     */
    static @NotNull Integer readAmount(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        int amount = JsonObjectReader.toInt(value, location);

        if (amount < 0) {
            throw Exceptions.newIOException("{0}: the amount {1} is negative.", location, amount);
        }

        return amount;
    }

    /**
     * Reads a detection range: a JSON integer, at least {@link #DETECTION_WITHIN_SIGHT}.
     */
    private static @NotNull Integer readRange(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        int range = JsonObjectReader.toInt(value, location);

        if (range < DETECTION_WITHIN_SIGHT) {
            throw Exceptions.newIOException("{0}: the detection range {1} is below {2}.", location, range, DETECTION_WITHIN_SIGHT);
        }

        return range;
    }


    private UnitProperties() {
    }
}
