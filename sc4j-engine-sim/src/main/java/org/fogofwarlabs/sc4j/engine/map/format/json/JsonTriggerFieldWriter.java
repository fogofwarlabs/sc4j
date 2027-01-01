package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.DataKey;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.map.MapDataView;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes the fields of one condition, action or player selector object of the engine map format, passed to a {@link JsonConditionWriter},
 * {@link JsonActionWriter} or {@link JsonPlayerSelectorWriter}; the counterpart of {@link JsonTriggerFieldReader}. Besides raw values ({@link #set})
 * it writes the shared operand forms that {@link JsonTriggerFieldReader} reads: players, content types by content id, regions and variables by their
 * name in the map, comparisons, operations and the unit filter of the unit conditions and actions.
 */
public final class JsonTriggerFieldWriter {
    /**
     * The field that names the type of the object.
     */
    private static final @NotNull String TYPE_FIELD = "type";

    private final @NotNull String location;

    private final @NotNull JsonTriggerTypes triggerTypes;
    private final @NotNull MapDataView map;

    private final @NotNull Map<@NotNull String, @Nullable Object> object;

    /**
     * Creates a {@link JsonTriggerFieldWriter} instance without fields.
     *
     * @param location     the location of the condition, action or player selector object, for diagnostics
     * @param triggerTypes the selector types the players of the object are written with
     * @param map          the data of the written map, with its {@link StandardMapData}
     */
    public JsonTriggerFieldWriter(@NotNull String location, @NotNull JsonTriggerTypes triggerTypes, @NotNull MapDataView map) {
        this.location = location;

        this.triggerTypes = triggerTypes;
        this.map          = map;

        this.object = new LinkedHashMap<>();
    }


    /**
     * Finds the data of an extension of the map: of the engine map format ({@link StandardMapData}) or of a mod section
     * ({@link JsonSectionWriter}).
     *
     * @param <T> the type of the data
     * @param key the key of the extension
     * @return the data, or {@code null} if the map has none of the key
     */
    public <T> @Nullable T findMapData(@NotNull DataKey<T> key) {
        return this.map.find(key);
    }

    /**
     * Returns the data of an extension of the map that must be present.
     *
     * @param <T> the type of the data
     * @param key the key of the extension
     * @return the data
     * @throws IOException if the map has no data of the key
     */
    public <T> @NotNull T requireMapData(@NotNull DataKey<T> key) throws IOException {
        T data = this.map.find(key);

        if (data == null) {
            throw Exceptions.newIOException("{0}: the map has no data {1}.", this.location, key);
        }

        return data;
    }

    /**
     * Sets a raw field, replacing a previous value of the field.
     *
     * @param field the field name
     * @param value a value {@link org.fogofwarlabs.sc4j.base.json.JsonWriterUtils#write} writes
     */
    public void set(@NotNull String field, @Nullable Object value) {
        this.object.put(field, value);
    }

    /**
     * Writes a player operand: the slot index of a {@link SlotPlayerSelector}, else the first selector type that writes the selector, as its
     * name if it has no fields and as an object with its {@code type} and fields otherwise.
     *
     * @param field  the field name, such as {@code "player"}
     * @param player the player selector
     * @throws IOException if no selector type writes the selector
     */
    public void setPlayer(@NotNull String field, @NotNull PlayerSelector player) throws IOException {
        if (player instanceof SlotPlayerSelector slot) {
            this.object.put(field, slot.getSlotIndex());

            return;
        }

        for (String name : this.triggerTypes.getPlayerSelectorNames()) {
            JsonPlayerSelectorWriter writer = this.triggerTypes.findPlayerSelectorWriter(name);
            JsonTriggerFieldWriter fields = new JsonTriggerFieldWriter(this.location + "." + field, this.triggerTypes, this.map);

            if (writer != null && writer.write(player, fields)) {
                this.object.put(field, fields.object.isEmpty() ? name : fields.toTypedObject(name));

                return;
            }
        }

        throw Exceptions.newIOException("{0}.{1}: no player selector type writes {2}.", this.location, field, player.getClass().getName());
    }

    /**
     * Writes a content type operand by its content id.
     *
     * @param field the field name, such as {@code "unitType"}
     * @param type  the type, or {@code null} to write no field
     */
    public void setType(@NotNull String field, @Nullable ContentType type) {
        if (type != null) {
            this.object.put(field, type.getId().toString());
        }
    }

    /**
     * Writes a region operand by the name of a location of the map.
     *
     * @param field  the field name, such as {@code "location"}
     * @param region the region, or {@code null} to write no field
     * @throws IOException if the region is not a location of the map
     */
    public void setRegion(@NotNull String field, @Nullable WorldRegion region) throws IOException {
        if (region == null) {
            return;
        }

        for (RectangleRegion location : this.requireMapData(StandardMapData.KEY).getLocations()) {
            if (location == region) {
                this.object.put(field, location.getName());

                return;
            }
        }

        throw Exceptions.newIOException("{0}.{1}: the region {2} is not a location of the map.", this.location, field, region);
    }

    /**
     * Writes a variable operand by the name of a variable of the map.
     *
     * @param field    the field name, such as {@code "variable"}
     * @param variable the variable
     * @throws IOException if the variable is not one of the map
     */
    public void setVariable(@NotNull String field, @NotNull TriggerVariable variable) throws IOException {
        if (!this.requireMapData(StandardMapData.KEY).getVariables().contains(variable)) {
            throw Exceptions.newIOException("{0}.{1}: the variable {2} is not a variable of the map.", this.location, field, variable);
        }

        this.object.put(field, variable.getName());
    }

    /**
     * Writes a comparison operand by name.
     *
     * @param field      the field name, such as {@code "comparison"}
     * @param comparison the comparison
     */
    public void setComparison(@NotNull String field, @NotNull Comparison comparison) {
        this.object.put(field, comparison.getMapName());
    }

    /**
     * Writes an operation operand by name.
     *
     * @param field     the field name, such as {@code "operation"}
     * @param operation the operation
     */
    public void setOperation(@NotNull String field, @NotNull ValueOperation operation) {
        this.object.put(field, operation.getMapName());
    }

    /**
     * Writes a number operand.
     *
     * @param field the field name, such as {@code "amount"}
     * @param value the number
     */
    public void setInt(@NotNull String field, int value) {
        this.object.put(field, value);
    }

    /**
     * Writes a text operand.
     *
     * @param field the field name, such as {@code "text"}
     * @param value the text
     */
    public void setText(@NotNull String field, @NotNull String value) {
        this.object.put(field, value);
    }

    /**
     * Writes the unit filter of the unit conditions and actions: {@code player}, and {@code unitType}, {@code unitTag} (the content id of a
     * {@link UnitTag}) and {@code location} where the filter has them.
     *
     * @param units the unit filter
     * @throws IOException if no selector type writes the filter's players or its region is not a location of the map
     */
    public void setUnitFilter(@NotNull TriggerUnitFilter units) throws IOException {
        this.setPlayer("player", units.getPlayer());
        this.setType("unitType", units.findUnitType());
        this.setType("unitTag", units.findUnitTag());
        this.setRegion("location", units.findRegion());
    }

    /**
     * Creates the written object of a type: the type name, then the written fields in the order they were first set, the values in the forms of
     * {@link org.fogofwarlabs.sc4j.base.json.JsonWriterUtils}.
     *
     * @param name the type name
     * @return the created object
     * @throws IOException if the type wrote a field {@code type}
     */
    @NotNull Map<@NotNull String, @Nullable Object> toTypedObject(@NotNull String name) throws IOException {
        Map<String, Object> typed = new LinkedHashMap<>();

        if (this.object.containsKey(TYPE_FIELD)) {
            throw Exceptions.newIOException("{0}.{1}: the field names the type and is not a field of the type {2}.", this.location, TYPE_FIELD, name);
        }

        typed.put(TYPE_FIELD, name);
        typed.putAll(this.object);

        return typed;
    }
}
