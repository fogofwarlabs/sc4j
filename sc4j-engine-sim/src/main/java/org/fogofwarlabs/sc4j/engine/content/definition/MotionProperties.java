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
 * {@link #getProperties()}. A data file names each property by its name; a mod adds its own properties to the kind through the content registry.
 */
public final class MotionProperties {
    /**
     * The top speed.
     */
    public static final @NotNull IntProperty TOP_SPEED = new IntProperty("topSpeed");
    /**
     * The acceleration.
     */
    public static final @NotNull IntProperty ACCELERATION = new IntProperty("acceleration");
    /**
     * The distance in which the entity stops.
     */
    public static final @NotNull IntProperty STOPPING_DISTANCE = new IntProperty("stoppingDistance");
    /**
     * The turn rate.
     */
    public static final @NotNull IntProperty TURN_RATE = new IntProperty("turnRate");
    /**
     * Whether the entity accelerates while it turns.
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
