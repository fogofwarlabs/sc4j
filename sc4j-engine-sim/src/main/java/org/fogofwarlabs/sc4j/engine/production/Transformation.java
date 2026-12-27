package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Turns a unit of a type into a unit of another type in place: the target type, the ticks it takes and its cost. A unit type lists the
 * transformations of its units ({@link UnitProperties#TRANSFORMATIONS}); the transformation system starts, runs and cancels them
 * ({@link TransformationSystem}). A data file writes a transformation as {@code {"target": "tower", "time": 120, "cost": {"ore": 50}}}, with
 * {@code time} and {@code cost} optional.
 */
public final class Transformation {
    private static final @NotNull String TARGET_FIELD = "target";
    private static final @NotNull String TIME_FIELD = "time";
    private static final @NotNull String COST_FIELD = "cost";
    private static final @NotNull Set<@NotNull String> FIELDS = Set.of(TARGET_FIELD, TIME_FIELD, COST_FIELD);

    /**
     * Creates a {@link Transformation} instance.
     *
     * @param target the unit type the unit becomes
     * @param time   the ticks the transformation takes, {@code 0} or more
     * @param cost   what starting the transformation costs
     * @return the created {@link Transformation} instance
     * @throws IllegalArgumentException if the ticks are negative
     */
    public static @NotNull Transformation of(@NotNull UnitType target, int time, @NotNull ResourceCost cost) {
        if (time < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid time of a transformation: {0}", time);
        }

        return new Transformation(target, time, cost);
    }

    /**
     * Reads a list of transformations from a data file: an array of objects of a {@code target} unit type id, an optional {@code time} in ticks
     * and an optional {@code cost} from resource kind ids to amounts.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids
     * @return the transformations in array order, unmodifiable
     * @throws IOException if the value is not such an array, has a negative time or names a missing type
     */
    public static @NotNull List<@NotNull Transformation> readList(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        List<?> elements = JsonObjectReader.toArray(value, location);
        List<Transformation> transformations = new ArrayList<>(elements.size());

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader transformation = JsonObjectReader.of(elements.get(index), JsonObjectReader.getElementLocation(location, index));

            for (Object name : transformation.getNames()) {
                if (!FIELDS.contains(String.valueOf(name))) {
                    throw Exceptions.newIOException("{0}: unknown field.", transformation.getLocation(String.valueOf(name)));
                }
            }

            UnitType target = context.resolve(UnitType.KIND, transformation.getText(TARGET_FIELD), transformation.getLocation(TARGET_FIELD));
            int time = transformation.getInt(TIME_FIELD, 0);
            Object costValue = transformation.get(COST_FIELD);

            if (time < 0) {
                throw Exceptions.newIOException("{0}: the time {1} is negative.", transformation.getLocation(TIME_FIELD), time);
            }

            ResourceCost cost = costValue != null ? UnitProperties.COST.readJson(costValue, transformation.getLocation(COST_FIELD), context)
                                                  : ResourceCost.NONE;

            transformations.add(new Transformation(target, time, cost));
        }

        return List.copyOf(transformations);
    }


    private final @NotNull UnitType target;
    private final int time;
    private final @NotNull ResourceCost cost;

    private Transformation(@NotNull UnitType target, int time, @NotNull ResourceCost cost) {
        this.target = target;
        this.time   = time;
        this.cost   = cost;
    }

    /**
     * @return the unit type the unit becomes
     */
    public @NotNull UnitType getTarget() {
        return this.target;
    }

    /**
     * @return the ticks the transformation takes, {@code 0} or more
     */
    public int getTime() {
        return this.time;
    }

    /**
     * @return what starting the transformation costs
     */
    public @NotNull ResourceCost getCost() {
        return this.cost;
    }


    /**
     * @return the target type and the time, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.target + " (" + this.time + " ticks)";
    }
}
