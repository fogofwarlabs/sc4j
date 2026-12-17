package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Declares the engine properties of the motion profiles ({@link MotionProfile#KIND}), which every content registers in the order of
 * {@link #getProperties()}.
 */
public final class MotionProperties {
    /**
     * The top speed, fixed-point world units per tick.
     */
    public static final @NotNull IntProperty TOP_SPEED = new IntProperty("topSpeed");
    /**
     * The speed change per tick, fixed-point.
     */
    public static final @NotNull IntProperty ACCELERATION = new IntProperty("acceleration");
    /**
     * The distance in which the entity stops from the top speed at the acceleration, fixed-point.
     */
    public static final @NotNull IntProperty STOPPING_DISTANCE = new IntProperty("stoppingDistance");
    /**
     * The direction steps the entity turns per tick.
     */
    public static final @NotNull IntProperty TURN_RATE = new IntProperty("turnRate");
    /**
     * Whether the turn rate of the entity grows by one each tick it turns; {@code false} by default.
     */
    public static final @NotNull BooleanProperty ACCELERATING_TURN = new BooleanProperty("acceleratingTurn", false);
    /**
     * The visual a projectile that the profile moves shows; none by default. A unit shows the visual of its unit type.
     */
    public static final @NotNull ReferenceProperty<VisualType> VISUAL = new ReferenceProperty<>("visual", VisualType.KIND);

    private static final @NotNull List<@NotNull TypeProperty<?>> PROPERTIES = List.of(TOP_SPEED, ACCELERATION, STOPPING_DISTANCE, TURN_RATE,
                                                                                      ACCELERATING_TURN, VISUAL);

    /**
     * @return the engine properties of the kind in registration order
     */
    public static @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return PROPERTIES;
    }

    private MotionProperties() {
    }
}
