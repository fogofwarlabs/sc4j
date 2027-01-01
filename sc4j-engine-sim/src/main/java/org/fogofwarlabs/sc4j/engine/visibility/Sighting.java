package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds what a {@link SightingMemory} keeps of one unit: its type, owner, position, bounds and look when its player last saw it, and the game time
 * of that sight. The look is what the unit's visual showed: the visual type, the kind of the animation it played, the frame and the heading. The
 * unit itself may have moved, changed or left the game since.
 */
public final class Sighting {
    private final @NotNull EntityPool<Unit> units;
    private final @NotNull TypeTable<UnitType> unitTypes;
    private final long unitReference;
    private final int unitIndex;

    private @NotNull UnitType type;
    private @Nullable Player owner;

    private @Nullable VisualType visualType;
    private @Nullable AnimationKind animationKind;
    private int visualFrame;
    private @NotNull Direction heading;

    private int x;
    private int y;
    private int left;
    private int top;
    private int right;
    private int bottom;

    private int seenTime;
    private boolean seen;

    /**
     * Creates a {@link Sighting} instance of a unit.
     *
     * @param units         the unit pool of the game
     * @param unitTypes     the unit type table of the game
     * @param unitReference the encoded reference to the unit ({@link EntityPool#encodeRef})
     * @param unitIndex     the unit's index in its pool
     * @param type          the unit's type when seen
     * @param heading       the unit's heading when seen
     */
    Sighting(@NotNull EntityPool<Unit> units, @NotNull TypeTable<UnitType> unitTypes, long unitReference, int unitIndex, @NotNull UnitType type,
             @NotNull Direction heading) {
        this.units         = units;
        this.unitTypes     = unitTypes;
        this.unitReference = unitReference;
        this.unitIndex     = unitIndex;

        this.type  = type;
        this.owner = null;

        this.visualType    = null;
        this.animationKind = null;
        this.visualFrame   = 0;
        this.heading       = heading;

        this.x      = 0;
        this.y      = 0;
        this.left   = 0;
        this.top    = 0;
        this.right  = 0;
        this.bottom = 0;

        this.seenTime = 0;
        this.seen     = false;
    }

    /**
     * Finds the seen unit while it is in its pool slot.
     *
     * @return the unit, or {@code null} if its slot was freed or holds another unit since
     */
    public @Nullable Unit findUnit() {
        return this.units.resolveEncoded(this.unitReference);
    }

    /**
     * @return the unit's type when seen
     */
    public @NotNull UnitType getType() {
        return this.type;
    }

    /**
     * @return the unit's owner when seen, or {@code null} for none
     */
    public @Nullable Player findOwner() {
        return this.owner;
    }

    /**
     * Checks whether the unit's type when seen has a tag ({@link UnitProperties#TAGS}).
     *
     * @param tag the tag
     * @return {@code true} if the type has the tag, {@code false} otherwise
     */
    public boolean hasTag(@NotNull UnitTag tag) {
        return this.unitTypes.has(UnitProperties.TAGS, this.type, tag);
    }

    /**
     * Finds the movement layer of the unit's type when seen ({@link UnitProperties#MOVEMENT_LAYER}).
     *
     * @return the movement layer, or {@code null} if the type names none
     */
    public @Nullable MovementLayer findMovementLayer() {
        return this.unitTypes.get(UnitProperties.MOVEMENT_LAYER, this.type);
    }

    /**
     * @return the visual type the unit showed when seen, or {@code null} for none
     */
    public @Nullable VisualType findVisualType() {
        return this.visualType;
    }

    /**
     * @return the kind of the animation the unit played when seen, or {@code null} for none
     */
    public @Nullable AnimationKind findAnimationKind() {
        return this.animationKind;
    }

    /**
     * @return the frame the unit's visual showed when seen; the facing row comes from the heading
     */
    public int getVisualFrame() {
        return this.visualFrame;
    }

    /**
     * @return the direction the unit faced when seen
     */
    public @NotNull Direction getHeading() {
        return this.heading;
    }

    /**
     * @return the world x of the unit's position when seen
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the world y of the unit's position when seen
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the left edge of the unit's bounds when seen
     */
    public int getLeft() {
        return this.left;
    }

    /**
     * @return the top edge of the unit's bounds when seen
     */
    public int getTop() {
        return this.top;
    }

    /**
     * @return the right edge of the unit's bounds when seen, inclusive
     */
    public int getRight() {
        return this.right;
    }

    /**
     * @return the bottom edge of the unit's bounds when seen, inclusive
     */
    public int getBottom() {
        return this.bottom;
    }

    /**
     * @return the game time of the last sight, in ticks
     */
    public int getSeenTime() {
        return this.seenTime;
    }

    /**
     * @return the encoded reference to the unit
     */
    long getUnitReference() {
        return this.unitReference;
    }

    /**
     * @return the unit's index in its pool
     */
    int getUnitIndex() {
        return this.unitIndex;
    }

    /**
     * @return {@code true} if the running update saw the unit, {@code false} otherwise
     */
    boolean isSeen() {
        return this.seen;
    }

    /**
     * Sets whether the running update saw the unit.
     *
     * @param seen {@code true} if the update saw the unit, {@code false} otherwise
     */
    void setSeen(boolean seen) {
        this.seen = seen;
    }


    /**
     * Checks whether the unit's bounds when seen hold a world position, edges inclusive.
     *
     * @param positionX the world x
     * @param positionY the world y
     * @return {@code true} if the bounds hold the position, {@code false} otherwise
     */
    public boolean contains(int positionX, int positionY) {
        return positionX >= this.left && positionX <= this.right && positionY >= this.top && positionY <= this.bottom;
    }

    /**
     * Sets what the sight shows of the unit.
     *
     * @param type     the unit's type
     * @param owner    the unit's owner, or {@code null} for none
     * @param seenTime the game time of the sight
     */
    void show(@NotNull UnitType type, @Nullable Player owner, int seenTime) {
        this.type     = type;
        this.owner    = owner;
        this.seenTime = seenTime;
    }

    /**
     * Sets how the sight shows the unit's visual.
     *
     * @param visualType    the visual type, or {@code null} for none
     * @param animationKind the kind of the animation the unit plays, or {@code null} for none
     * @param visualFrame   the frame the visual shows
     * @param heading       the direction the unit faces
     */
    void pose(@Nullable VisualType visualType, @Nullable AnimationKind animationKind, int visualFrame, @NotNull Direction heading) {
        this.visualType    = visualType;
        this.animationKind = animationKind;
        this.visualFrame   = visualFrame;
        this.heading       = heading;
    }

    /**
     * Sets where the sight shows the unit.
     *
     * @param x      the world x of the position
     * @param y      the world y of the position
     * @param left   the left edge of the bounds
     * @param top    the top edge of the bounds
     * @param right  the right edge of the bounds, inclusive
     * @param bottom the bottom edge of the bounds, inclusive
     */
    void place(int x, int y, int left, int top, int right, int bottom) {
        this.x      = x;
        this.y      = y;
        this.left   = left;
        this.top    = top;
        this.right  = right;
        this.bottom = bottom;
    }
}
