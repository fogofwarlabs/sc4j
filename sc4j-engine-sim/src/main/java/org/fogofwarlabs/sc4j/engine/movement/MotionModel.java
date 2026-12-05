package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.PositionedEntity;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Moves objects by their motion profiles: the engine's general motion model, whose constants are the data of its {@link Builder}. The standard
 * movement and projectile systems move their units and projectiles with the model the mod gives them, over the motion state of their pools
 * ({@link MotionState}); a mod with its own motion algorithm moves its objects over the same state and {@link MotionStep} instead.
 * <p>
 * Directions have the steps of {@link #getDirectionResolution()} per full turn, growing clockwise from up; the direction toward a point is the
 * nearest step. Speeds, accelerations, exact positions and the components of a direction vector are fixed-point values of the engine's format
 * ({@link FixedPointUtils#FRACTION_BITS} fraction bits); positions are {@code int} world units, so an exact position reaches
 * {@code 2^(31 - FixedPointUtils.FRACTION_BITS)} world units on either side of {@code 0}. Distances are Euclidean, rounded toward zero.
 * <p>
 * One motion step ({@link #update}, the step's commit, then {@link #updateFacing}): the desired movement direction points at the waypoint, or at
 * the direction target when the object stands on its waypoint, and the movement direction turns toward it by the turn rate; the speed changes by
 * the movement control ({@link #updateSpeed}); an accelerating object moves by its velocity and stops on its waypoint when the step would pass it;
 * then the heading turns toward the desired direction by the turn rate, and the turn rate of a motion profile with an accelerating turn grows by
 * one.
 * <p>
 * The model is neutral: the speed follows the motion profile, or drops to {@code 0} at the destination with {@link MovementControl#INSTANT_STOP}.
 * A game whose speed follows rules of its own, such as a speed its animations give or a stop before a sharp turn, keeps them in its own motion
 * algorithm over {@link MotionState} and {@link MotionStep}.
 * <p>
 * Determinism contract: the tables are computed once in integer arithmetic (a sine series in fixed point); every operation reads and writes
 * only the moved object and the step it is given, draws no random value and allocates nothing.
 */
public final class MotionModel {

    /**
     * The number of half turns of a full turn.
     */
    private static final int HALVES = 2;
    /**
     * The number of quarter turns of a full turn.
     */
    private static final int QUARTERS = 4;
    /**
     * The fraction bits of the fixed-point angles and sines the tables are computed with.
     */
    private static final int TABLE_FRACTION_BITS = 30;
    /**
     * A quarter turn in radians with {@link #TABLE_FRACTION_BITS} fraction bits.
     */
    private static final long QUARTER_TURN_RADIANS = 1_686_629_713L;
    /**
     * The number of factors of the factorial each further term of the sine series divides by.
     */
    private static final int SERIES_STEP = 2;
    /**
     * The fraction bits of the slopes the direction search compares.
     */
    private static final int SLOPE_BITS = 16;
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;
    /**
     * The factor of the squared speed in the calculated stopping distance: the squared speed divided by twice the acceleration.
     */
    private static final long STOPPING_DISTANCE_ACCELERATION_FACTOR = 2L;

    /**
     * Builds {@link MotionModel} instances: the constants of the motion.
     */
    public static final class Builder {
        private final int directionCount;

        private int brakingCheckDistance;
        private int brakingMarginPercent;

        /**
         * Creates a {@link Builder} instance with the neutral settings: no braking before a turn and a braking margin of the whole turn distance.
         *
         * @param directionCount the number of direction steps of a full turn, a multiple of four, at least four
         * @throws IllegalArgumentException if the direction count is below four or not a multiple of four
         */
        public Builder(int directionCount) {
            if (directionCount < QUARTERS || directionCount % QUARTERS != 0) {
                throw Exceptions.newIllegalArgumentException("Invalid direction count: {0}", directionCount);
            }

            this.directionCount = directionCount;

            this.brakingCheckDistance = 0;
            this.brakingMarginPercent = PERCENT;
        }

        /**
         * Sets the distance to its waypoint within which an object that must still turn brakes when the turn takes longer than the way left.
         *
         * @param brakingCheckDistance the distance in world units, at least {@code 0}; {@code 0} never brakes for a turn
         * @return this instance for chaining
         * @throws IllegalArgumentException if the distance is negative
         */
        public @NotNull Builder setBrakingCheckDistance(int brakingCheckDistance) {
            this.brakingCheckDistance = requireNotNegative(brakingCheckDistance);

            return this;
        }

        /**
         * Sets the share of the distance an object covers while it turns that the braking before a turn compares with the way left.
         *
         * @param brakingMarginPercent the share in percent, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the share is negative
         */
        public @NotNull Builder setBrakingMarginPercent(int brakingMarginPercent) {
            this.brakingMarginPercent = requireNotNegative(brakingMarginPercent);

            return this;
        }

        /**
         * Builds a {@link MotionModel} instance with these settings.
         *
         * @return the built {@link MotionModel} instance
         */
        public @NotNull MotionModel build() {
            return new MotionModel(this);
        }
    }

    /**
     * Calculates the sine of an angle by its series.
     *
     * @param angle the angle in radians with {@link #TABLE_FRACTION_BITS} fraction bits, {@code 0} up to a quarter turn
     * @return the sine with {@link #TABLE_FRACTION_BITS} fraction bits
     */
    private static long sine(long angle) {
        long sum = angle;
        long term = angle;

        for (int factor = SERIES_STEP; term != 0; factor += SERIES_STEP) {
            term = (term * angle >> TABLE_FRACTION_BITS) * angle >> TABLE_FRACTION_BITS;
            term = -term / ((long) factor * (factor + 1));
            sum += term;
        }

        return sum;
    }

    /**
     * Rounds a value with {@link #TABLE_FRACTION_BITS} fraction bits to {@link FixedPointUtils#FRACTION_BITS} fraction bits, halves away from zero.
     */
    private static int roundComponent(long value) {
        int shift = TABLE_FRACTION_BITS - FixedPointUtils.FRACTION_BITS;
        long half = 1L << (shift - 1);

        return (int) (value >= 0 ? value + half >> shift : -(-value + half >> shift));
    }

    private static int requireNotNegative(int value) {
        if (value < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid negative motion setting: {0}", value);
        }

        return value;
    }

    private final @NotNull DirectionResolution directions;

    private final int brakingCheckDistance;
    private final int brakingMarginPercent;

    private final int @NotNull [] horizontalComponents;
    private final int @NotNull [] verticalComponents;
    private final long @NotNull [] slopeThresholds;

    private MotionModel(@NotNull Builder builder) {
        int quarterTurn = builder.directionCount / QUARTERS;
        long[] quarterSines = new long[quarterTurn + 1];

        for (int step = 0; step <= quarterTurn; step++) {
            quarterSines[step] = sine(QUARTER_TURN_RADIANS * step / quarterTurn);
        }

        this.directions = new DirectionResolution(builder.directionCount);

        this.brakingCheckDistance = builder.brakingCheckDistance;
        this.brakingMarginPercent = builder.brakingMarginPercent;

        this.horizontalComponents = new int[builder.directionCount];
        this.verticalComponents   = new int[builder.directionCount];
        this.slopeThresholds      = new long[quarterTurn];

        for (int direction = 0; direction < builder.directionCount; direction++) {
            int quadrant = direction / quarterTurn;
            int offset = direction % quarterTurn;
            long rising = quarterSines[offset];
            long falling = quarterSines[quarterTurn - offset];
            // Clockwise from up: x = sin, y = -cos of the angle; each quadrant mirrors the first one.
            long horizontal = quadrant == 0 ? rising : quadrant == 1 ? falling : quadrant == 2 ? -rising : -falling;
            long vertical = quadrant == 0 ? -falling : quadrant == 1 ? rising : quadrant == 2 ? falling : -rising;

            this.horizontalComponents[direction] = roundComponent(horizontal);
            this.verticalComponents[direction]   = roundComponent(vertical);
        }

        for (int step = 0; step < quarterTurn; step++) {
            long angle = QUARTER_TURN_RADIANS * (HALVES * step + 1) / (HALVES * quarterTurn);

            this.slopeThresholds[step] = (sine(angle) << SLOPE_BITS) / sine(QUARTER_TURN_RADIANS - angle);
        }
    }

    /**
     * @return the resolution of the directions: the direction steps of a full turn
     */
    public @NotNull DirectionResolution getDirectionResolution() {
        return this.directions;
    }

    /**
     * @return the distance in world units to its waypoint within which an object brakes for a turn
     */
    public int getBrakingCheckDistance() {
        return this.brakingCheckDistance;
    }

    /**
     * @return the share in percent of the distance covered while turning that the braking before a turn compares with the way left
     */
    public int getBrakingMarginPercent() {
        return this.brakingMarginPercent;
    }

    /**
     * Calculates the nearest direction of a delta in world units: up for a delta of {@code (0, 0)}.
     *
     * @param horizontal the horizontal delta in world units
     * @param vertical   the vertical delta in world units
     * @return the direction, {@code 0} up to the direction count less one
     */
    public int calculateDirection(int horizontal, int vertical) {
        int directionCount = this.directions.getStepCount();
        int quarterTurn = directionCount / QUARTERS;

        if (horizontal == 0) {
            return vertical > 0 ? directionCount / HALVES : 0;
        }

        long slope = (Math.abs((long) vertical) << SLOPE_BITS) / Math.abs((long) horizontal);
        int lower = 0;
        int upper = quarterTurn;

        while (lower < upper) {
            int middle = (lower + upper) >>> 1;

            if (slope <= this.slopeThresholds[middle]) {
                upper = middle;
            } else {
                lower = middle + 1;
            }
        }

        int base = horizontal > 0 ? quarterTurn : quarterTurn * (QUARTERS - 1);
        boolean clockwise = (horizontal > 0) == (vertical >= 0);

        return this.directions.normalize(clockwise ? base + lower : base - lower);
    }

    /**
     * Calculates the horizontal component of a direction vector scaled by a distance.
     *
     * @param direction the direction, read modulo the direction count
     * @param distance  the signed length
     * @return the horizontal component, in the unit of the distance
     */
    public int getVectorX(int direction, int distance) {
        return (int) ((long) this.horizontalComponents[this.directions.normalize(direction)] * distance >> FixedPointUtils.FRACTION_BITS);
    }

    /**
     * Calculates the vertical component of a direction vector scaled by a distance.
     *
     * @param direction the direction, read modulo the direction count
     * @param distance  the signed length
     * @return the vertical component, in the unit of the distance
     */
    public int getVectorY(int direction, int distance) {
        return (int) ((long) this.verticalComponents[this.directions.normalize(direction)] * distance >> FixedPointUtils.FRACTION_BITS);
    }

    /**
     * Calculates the prospective motion of one movement step into a step: turns the object, updates its speed and computes the next position,
     * then restores the movement flags the calculation changed.
     *
     * @param step       receives the prospective values
     * @param motion     the motion state of the object
     * @param object     the moving object
     * @param properties reads the motion profile values of the object
     */
    public void update(@NotNull MotionStep step, @NotNull MotionState motion, @NotNull PositionedEntity object,
                       @NotNull MotionProfileSource properties) {
        MovementFlags originalFlags = motion.getMovementFlags(object);

        step.setPreMovementFlags(originalFlags);

        this.updateDirection(motion, object);
        this.updateSpeed(motion, object, properties);
        this.calculateValues(step, motion, object);

        motion.setMovementFlags(object, originalFlags);
    }

    /**
     * @param motion the motion state of the object
     * @param object the moving object
     * @return {@code true} if the object stands on its movement destination, {@code false} otherwise
     */
    public boolean isAtMovementDestination(@NotNull MotionState motion, @NotNull PositionedEntity object) {
        return motion.getMovementDestinationX(object) == object.getPositionX() && motion.getMovementDestinationY(object) == object.getPositionY();
    }

    /**
     * Updates the accelerating flag and the animation requests of a step without moving the object: an object away from its destination starts
     * to accelerate and starts its walking animation, an object at its destination stops accelerating and stops its walking animation.
     *
     * @param step   receives the animation requests
     * @param motion the motion state of the object
     * @param object the moving object
     */
    public void updateMovementFlags(@NotNull MotionStep step, @NotNull MotionState motion, @NotNull PositionedEntity object) {
        step.setStartingMovement(false);
        step.setStoppingMovement(false);

        MovementFlags flags = motion.getMovementFlags(object);

        if (!this.isAtMovementDestination(motion, object)) {
            if (!flags.contains(MovementFlag.ACCELERATING)) {
                motion.setMovementFlags(object, flags.with(MovementFlag.ACCELERATING));
                step.setStartingMovement(true);
            }
        } else if (flags.contains(MovementFlag.ACCELERATING)) {
            motion.setMovementFlags(object, flags.without(MovementFlag.ACCELERATING));
            step.setStoppingMovement(true);
        }
    }

    private void calculateValues(@NotNull MotionStep step, @NotNull MotionState motion, @NotNull PositionedEntity object) {
        this.updateMovementFlags(step, motion, object);

        int speed = motion.getCurrentSpeed(object);
        int horizontal = motion.getFixedPositionX(object);
        int vertical = motion.getFixedPositionY(object);
        int positionX = object.getPositionX();
        int positionY = object.getPositionY();

        step.setSpeed(speed);

        if (motion.getMovementFlags(object).contains(MovementFlag.ACCELERATING) && speed != 0) {
            int targetX = motion.getMovementWaypointX(object) << FixedPointUtils.FRACTION_BITS;
            int targetY = motion.getMovementWaypointY(object) << FixedPointUtils.FRACTION_BITS;
            int distance = IntegerMathUtils.getDistance(horizontal, vertical, targetX, targetY);

            if (speed >= distance) {
                horizontal = targetX;
                vertical   = targetY;

                step.setSpeed(distance);
            } else {
                horizontal += motion.getVelocityX(object);
                vertical += motion.getVelocityY(object);
            }

            positionX = horizontal >> FixedPointUtils.FRACTION_BITS;
            positionY = vertical >> FixedPointUtils.FRACTION_BITS;
        }

        step.setPositionX(positionX);
        step.setPositionY(positionY);
        step.setFixedPositionX(horizontal);
        step.setFixedPositionY(vertical);
        step.setPostMovementFlags(motion.getMovementFlags(object));
    }

    /**
     * Points the desired direction at the waypoint, or at the direction target when the object stands on its waypoint, and applies the turn of
     * one tick.
     *
     * @param motion the motion state of the object
     * @param object the moving object
     */
    public void updateDirection(@NotNull MotionState motion, @NotNull PositionedEntity object) {
        int targetX = motion.getMovementWaypointX(object);
        int targetY = motion.getMovementWaypointY(object);

        if (targetX == object.getPositionX() && targetY == object.getPositionY()) {
            targetX = motion.getDirectionTargetX(object);
            targetY = motion.getDirectionTargetY(object);
        }

        int horizontal = targetX - object.getPositionX();
        int vertical = targetY - object.getPositionY();
        int direction = horizontal == 0 && vertical == 0 ? motion.getHeadingStep(object) : this.calculateDirection(horizontal, vertical);

        this.setDesiredDirection(motion, object, direction);
    }

    /**
     * Sets the desired movement direction and turns the movement direction toward it by the turn rate, refreshing the velocity when it changes.
     *
     * @param motion    the motion state of the object
     * @param object    the moving object
     * @param direction the desired direction
     */
    public void setDesiredDirection(@NotNull MotionState motion, @NotNull PositionedEntity object, int direction) {
        int desired = this.directions.normalize(direction);
        int heading = motion.getTargetHeadingStep(object);

        motion.setDesiredMovementDirectionStep(object, desired);

        if (heading != desired) {
            heading = this.directions.turnToward(heading, desired, motion.getTurnRate(object));
        }

        if (heading != motion.getMovementDirectionStep(object)) {
            motion.setMovementDirectionStep(object, heading);
            this.writeVelocity(motion, object, motion.getCurrentSpeed(object));
        }
    }

    /**
     * Turns the heading toward the desired movement direction by the turn rate; the turn rate of a motion profile with an accelerating turn
     * grows by one each tick, and the ordered flag clears once the object faces its direction.
     *
     * @param motion     the motion state of the object
     * @param object     the turning object
     * @param properties reads the motion profile values of the object
     */
    public void updateFacing(@NotNull MotionState motion, @NotNull PositionedEntity object, @NotNull MotionProfileSource properties) {
        MovementFlags movementFlags = motion.getMovementFlags(object);

        if (movementFlags.contains(MovementFlag.ACCELERATING) && !movementFlags.contains(MovementFlag.ORDERED)) {
            return;
        }

        int direction = motion.getDesiredMovementDirectionStep(object);
        int turn = motion.getTurnRate(object);
        int heading = this.directions.turnToward(motion.getHeadingStep(object), direction, turn);

        motion.setHeadingStep(object, heading);

        if (properties.isAcceleratingTurn(motion, object)) {
            motion.setTurnRate(object, turn + 1);
        }

        if (motion.getTargetHeadingStep(object) == direction && heading == direction) {
            motion.setMovementFlags(object, movementFlags.without(MovementFlag.ORDERED));
        }
    }

    /**
     * Updates the speed of one tick by the movement control: stops at once at the destination with {@link MovementControl#INSTANT_STOP}, else
     * decelerates at the destination, when the object must turn first or when it reaches its stopping distance, and accelerates toward the top
     * speed otherwise.
     *
     * @param motion     the motion state of the object
     * @param object     the moving object
     * @param properties reads the motion profile values of the object
     */
    public void updateSpeed(@NotNull MotionState motion, @NotNull PositionedEntity object, @NotNull MotionProfileSource properties) {
        MovementControl control = motion.getMovementControl(object);
        boolean atTarget = this.isAtMovementDestination(motion, object);
        MovementFlags flags = motion.getMovementFlags(object);

        if (control == MovementControl.INSTANT_STOP && atTarget) {
            motion.setMovementFlags(object, flags.without(MovementFlag.BRAKING));
            this.setSpeed(motion, object, 0);

            return;
        }

        this.setSpeed(motion, object, motion.getNextSpeed(object));

        boolean decelerate = atTarget || this.mustBrakeForTurn(motion, object);

        if (!decelerate && control == MovementControl.MOTION_PROFILE && !flags.contains(MovementFlag.MOVING)) {
            int remaining = IntegerMathUtils.getDistance(motion.getFixedPositionX(object), motion.getFixedPositionY(object),
                                                         motion.getMovementWaypointX(object) << FixedPointUtils.FRACTION_BITS,
                                                         motion.getMovementWaypointY(object) << FixedPointUtils.FRACTION_BITS);

            decelerate = this.calculateStoppingDistance(properties, motion, object) >= remaining;
        }

        int acceleration = motion.getAcceleration(object);
        long speed = (long) motion.getCurrentSpeed(object) + (decelerate ? -acceleration : acceleration);

        this.setSpeed(motion, object, speed > motion.getTopSpeed(object) ? motion.getTopSpeed(object) : (int) Math.max(speed, 0L));
    }

    /**
     * Checks whether an object near its waypoint must brake because its turn toward the desired direction takes longer than the way left: the
     * ticks of the turn times the next speed, times the braking margin, against the distance to the waypoint.
     */
    private boolean mustBrakeForTurn(@NotNull MotionState motion, @NotNull PositionedEntity object) {
        int turn = motion.getTurnRate(object);
        int difference = Math.abs(this.directions.getTurnDifference(motion.getMovementDirectionStep(object),
                                                                    motion.getDesiredMovementDirectionStep(object)));

        if (difference == 0 || turn <= 0) {
            return false;
        }

        int distance = IntegerMathUtils.getDistance(object.getPositionX(), object.getPositionY(),
                                                    motion.getMovementWaypointX(object), motion.getMovementWaypointY(object));

        if (distance >= this.brakingCheckDistance) {
            return false;
        }

        long ticks = (difference + turn - 1L) / turn;
        long turnDistance = (ticks * motion.getNextSpeed(object) >> FixedPointUtils.FRACTION_BITS) * this.brakingMarginPercent / PERCENT;

        return turnDistance > distance;
    }

    /**
     * Sets the current speed and refreshes the velocity when the speed changes.
     *
     * @param motion the motion state of the object
     * @param object the moving object
     * @param speed  the new current speed, fixed-point
     */
    public void setSpeed(@NotNull MotionState motion, @NotNull PositionedEntity object, int speed) {
        if (motion.getCurrentSpeed(object) != speed) {
            motion.setCurrentSpeed(object, speed);
            this.writeVelocity(motion, object, speed);
        }
    }

    /**
     * Sets the movement direction and refreshes the velocity when the direction changes.
     *
     * @param motion    the motion state of the object
     * @param object    the moving object
     * @param direction the new movement direction, read modulo the direction count
     */
    public void setDirection(@NotNull MotionState motion, @NotNull PositionedEntity object, int direction) {
        int normalized = this.directions.normalize(direction);

        if (motion.getMovementDirectionStep(object) != normalized) {
            motion.setMovementDirectionStep(object, normalized);
            this.writeVelocity(motion, object, motion.getCurrentSpeed(object));
        }
    }

    /**
     * Calculates the stopping distance of a moving object: {@code 0} at rest, without acceleration or with a movement control other than
     * {@link MovementControl#MOTION_PROFILE}, the motion profile's stopping distance at its top speed and acceleration, else the squared next speed
     * divided by twice the acceleration. The motion profile values are read only as far as the rule needs them.
     *
     * @param properties reads the motion profile values of the object
     * @param motion     the motion state of the object
     * @param object     the moving object
     * @return the stopping distance, fixed-point
     */
    public int calculateStoppingDistance(@NotNull MotionProfileSource properties, @NotNull MotionState motion, @NotNull PositionedEntity object) {
        int speed = motion.getNextSpeed(object);
        int acceleration = motion.getAcceleration(object);

        if (speed == 0 || acceleration <= 0 || motion.getMovementControl(object) != MovementControl.MOTION_PROFILE) {
            return 0;
        }

        if (speed == properties.getTopSpeed(motion, object) && acceleration == properties.getAcceleration(motion, object)) {
            return properties.getStoppingDistance(motion, object);
        }

        return (int) Math.min((long) speed * speed / (acceleration * STOPPING_DISTANCE_ACCELERATION_FACTOR), Integer.MAX_VALUE);
    }

    private void writeVelocity(@NotNull MotionState motion, @NotNull PositionedEntity object, int speed) {
        motion.setVelocityX(object, this.getVectorX(motion.getMovementDirectionStep(object), speed));
        motion.setVelocityY(object, this.getVectorY(motion.getMovementDirectionStep(object), speed));
    }
}
