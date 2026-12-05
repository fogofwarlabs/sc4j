package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.MovementLayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.TypeSetProperty;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads how the units of a type take part in movement, from the content tables of a game: the movement layer of the type, whether its layer has
 * pathing and collision ({@link MovementLayerProperties}), and its tags. The movement, pathfinding, collision and production systems and the group
 * arrival share these rules: a unit on a layer with pathing follows paths; a unit on a layer with collision collides with the units of its own
 * layer; a structure ({@link UnitTag#STRUCTURE}) on a layer with collision is an obstacle that units path around and that no unit pushes.
 * <p>
 * A unit without type is a unit on the ground layer ({@link MovementLayer#GROUND}) without tags. The rules read the tables of the game at every
 * call, so a value a map or a trigger changes counts at once; a call allocates nothing.
 */
public final class UnitLayerRules {
    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull TypeRegistry<UnitTag> unitTags;

    private final @NotNull IntColumn layers;
    private final @NotNull IntColumn tags;
    private final int tagWordCount;

    private final @NotNull BooleanColumn pathing;
    private final @NotNull BooleanColumn collision;

    private final int groundIndex;
    private final int structureIndex;

    /**
     * Creates a {@link UnitLayerRules} instance over the content tables of a game.
     *
     * @param content the content of the game
     */
    public UnitLayerRules(@NotNull GameContent content) {
        TypeTable<UnitType> unitTable = content.getTable(UnitType.KIND);
        TypeTable<MovementLayer> layerTable = content.getTable(MovementLayer.KIND);

        this.unitTypes = content.getDefinition().getTypes(UnitType.KIND);
        this.unitTags  = content.getDefinition().getTypes(UnitTag.KIND);

        this.layers       = unitTable.getColumn(UnitProperties.MOVEMENT_LAYER);
        this.tags         = unitTable.getColumn(UnitProperties.TAGS);
        this.tagWordCount = UnitProperties.TAGS.getWidth(content.getDefinition());

        this.pathing   = layerTable.getColumn(MovementLayerProperties.PATHING);
        this.collision = layerTable.getColumn(MovementLayerProperties.COLLISION);

        this.groundIndex    = layerTable.indexOf(MovementLayer.GROUND);
        this.structureIndex = this.unitTags.indexOf(UnitTag.STRUCTURE);
    }

    /**
     * Returns the movement layer index of a unit type.
     *
     * @param type the unit type, or {@code null} for a unit without type
     * @return the layer index in the content, the ground for a unit without type or a type without layer
     */
    public int getLayerIndex(@Nullable UnitType type) {
        int typeIndex = type != null ? this.unitTypes.indexOf(type) : TypeRegistry.NO_INDEX;
        int layerIndex = typeIndex != TypeRegistry.NO_INDEX ? this.layers.get(typeIndex) : TypeRegistry.NO_INDEX;

        return layerIndex != TypeRegistry.NO_INDEX ? layerIndex : this.groundIndex;
    }

    /**
     * Checks whether the units of a type follow paths around terrain and structures.
     *
     * @param type the unit type, or {@code null} for a unit without type
     * @return {@code true} if the type's layer has pathing, {@code false} otherwise
     */
    public boolean hasPathing(@Nullable UnitType type) {
        return this.pathing.get(this.getLayerIndex(type));
    }

    /**
     * Checks whether the units of a type collide with the units of their layer.
     *
     * @param type the unit type, or {@code null} for a unit without type
     * @return {@code true} if the type's layer has collision, {@code false} otherwise
     */
    public boolean hasCollision(@Nullable UnitType type) {
        return this.collision.get(this.getLayerIndex(type));
    }

    /**
     * Checks whether two unit types move on the same layer.
     *
     * @param type      a unit type, or {@code null} for a unit without type
     * @param otherType the other unit type, or {@code null} for a unit without type
     * @return {@code true} if both move on the same layer, {@code false} otherwise
     */
    public boolean isSameLayer(@Nullable UnitType type, @Nullable UnitType otherType) {
        return this.getLayerIndex(type) == this.getLayerIndex(otherType);
    }

    /**
     * Checks whether two unit types collide: both move on the same layer, and that layer has collision.
     *
     * @param type      a unit type, or {@code null} for a unit without type
     * @param otherType the other unit type, or {@code null} for a unit without type
     * @return {@code true} if units of the types collide, {@code false} otherwise
     */
    public boolean isColliding(@Nullable UnitType type, @Nullable UnitType otherType) {
        int layerIndex = this.getLayerIndex(type);

        return layerIndex == this.getLayerIndex(otherType) && this.collision.get(layerIndex);
    }

    /**
     * Checks whether a unit type has a tag.
     *
     * @param type the unit type, or {@code null} for a unit without type
     * @param tag  the tag
     * @return {@code true} if the type has the tag, {@code false} otherwise or without type
     */
    public boolean hasTag(@Nullable UnitType type, @NotNull UnitTag tag) {
        return this.hasTag(type, this.unitTags.indexOf(tag));
    }

    private boolean hasTag(@Nullable UnitType type, int tagIndex) {
        int typeIndex = type != null ? this.unitTypes.indexOf(type) : TypeRegistry.NO_INDEX;

        return typeIndex != TypeRegistry.NO_INDEX && TypeSetProperty.contains(this.tags, this.tagWordCount, typeIndex, tagIndex);
    }

    /**
     * Checks whether the units of a type are obstacles: structures ({@link UnitTag#STRUCTURE}) on a layer with collision.
     *
     * @param type the unit type, or {@code null} for a unit without type
     * @return {@code true} if the type is an obstacle, {@code false} otherwise
     */
    public boolean isObstacle(@Nullable UnitType type) {
        return this.hasTag(type, this.structureIndex) && this.hasCollision(type);
    }
}
