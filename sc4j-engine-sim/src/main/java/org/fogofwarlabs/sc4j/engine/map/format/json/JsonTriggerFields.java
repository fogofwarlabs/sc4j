package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.MapDataKey;
import org.fogofwarlabs.sc4j.engine.map.MapDataView;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Map;

/**
 * Reads the fields of one condition, action or player selector object of the engine map format, passed to a {@link JsonConditionReader},
 * {@link JsonActionReader} or {@link JsonPlayerSelectorReader}. Besides the raw object ({@link #getObject()}) and the data of the map read
 * before the triggers ({@link #findMapData}) it reads the shared operand forms:
 * <ul>
 *     <li>players: a slot index, the name of a selector type such as {@code "current"} (the default) or {@code "enemies"}, or an object with
 *     the {@code type} and the fields of a selector type such as {@code {"type": "team", "team": 1}} ({@link #getPlayer});</li>
 *     <li>content types by content id, such as {@code "my-mod:footman"} or {@code "sc4j:structure"} ({@link #findType});</li>
 *     <li>regions by the name of a location of the map ({@link #findRegion});</li>
 *     <li>variables by the name of a variable of the map ({@link #requireVariable});</li>
 *     <li>comparisons {@code "at-least"} (the default), {@code "at-most"} or {@code "exactly"} ({@link #getComparison});</li>
 *     <li>operations {@code "set"} (the default), {@code "add"} or {@code "subtract"} ({@link #getOperation});</li>
 *     <li>the unit filter of the unit conditions and actions: {@code player}, {@code unitType}, {@code unitTag}, {@code location}
 *     ({@link #getUnitFilter}).</li>
 * </ul>
 * Every violation is an {@link IOException} whose message names the file and the field path. A field of the object that its reader does not
 * read is one.
 */
public final class JsonTriggerFields {
    private final @NotNull JsonObjectReader object;

    private final @NotNull PropertyReadContext types;
    private final @NotNull JsonTriggerTypes triggerTypes;
    private final @NotNull MapDataView map;

    /**
     * Creates a {@link JsonTriggerFields} instance over one condition, action or player selector object.
     *
     * @param object       the object
     * @param types        resolves the content ids the object names
     * @param triggerTypes the selector types the players of the object name
     * @param map          the data of the map read before the triggers, with its {@link StandardMapData}
     */
    public JsonTriggerFields(@NotNull JsonObjectReader object, @NotNull PropertyReadContext types, @NotNull JsonTriggerTypes triggerTypes,
                             @NotNull MapDataView map) {
        this.object = object;

        this.types        = types;
        this.triggerTypes = triggerTypes;
        this.map          = map;
    }

    /**
     * @return the condition, action or player selector object
     */
    public @NotNull JsonObjectReader getObject() {
        return this.object;
    }


    /**
     * Finds the data of an extension of the map: of the engine map format ({@link StandardMapData}, whose triggers are not read yet) or of a mod
     * section ({@link JsonSectionReader}).
     *
     * @param <T> the type of the data
     * @param key the key of the extension
     * @return the data, or {@code null} if the map has none of the key
     */
    public <T> @Nullable T findMapData(@NotNull MapDataKey<T> key) {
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
    public <T> @NotNull T requireMapData(@NotNull MapDataKey<T> key) throws IOException {
        T data = this.map.find(key);

        if (data == null) {
            throw Exceptions.newIOException("{0}: the map has no data {1}.", this.object.getLocation(), key);
        }

        return data;
    }

    /**
     * Reads a player operand: no field for the player whose triggers run, a slot index, the name of a selector type or an object with the
     * {@code type} and the fields of a selector type ({@link JsonTriggerTypes#findPlayerSelector}).
     *
     * @param field the field name, such as {@code "player"}
     * @return the player selector
     * @throws IOException if the value is no slot index of {@code 0} or more and names no selector type, or if the selector's fields are invalid
     */
    public @NotNull PlayerSelector getPlayer(@NotNull String field) throws IOException {
        Object value = this.object.get(field);
        String location = this.object.getLocation(field);

        if (value == null) {
            return PlayerSelector.CURRENT;
        }

        if (value instanceof String name) {
            return this.readPlayerSelector(name, JsonObjectReader.of(Map.of(), location));
        }

        if (value instanceof Map<?, ?>) {
            JsonObjectReader selector = JsonObjectReader.of(value, location);

            return this.readPlayerSelector(selector.getText("type"), selector);
        }

        int slot = JsonObjectReader.toInt(value, location);

        if (slot < 0) {
            throw Exceptions.newIOException("{0}: invalid player slot {1}.", location, slot);
        }

        return PlayerSelector.ofSlot(slot);
    }

    private @NotNull PlayerSelector readPlayerSelector(@NotNull String name, @NotNull JsonObjectReader selector) throws IOException {
        JsonPlayerSelectorReader reader = this.triggerTypes.findPlayerSelector(name);

        if (reader == null) {
            throw Exceptions.newIOException("{0}: unknown player selector type {1}.", selector.getLocation(), name);
        }

        PlayerSelector player = reader.read(new JsonTriggerFields(selector, this.types, this.triggerTypes, this.map));

        selector.checkNoOtherFields();

        return player;
    }

    /**
     * Reads a content type operand by its content id.
     *
     * @param <T>   the identity type
     * @param kind  the kind of the type
     * @param field the field name, such as {@code "unitType"}
     * @return the type, or {@code null} if the object has no such field
     * @throws IOException if the value is not a content id of a type of the kind
     */
    public <T extends ContentType> @Nullable T findType(@NotNull ContentKind<T> kind, @NotNull String field) throws IOException {
        String id = this.object.findText(field);

        return id != null ? this.types.resolve(kind, id, this.object.getLocation(field)) : null;
    }

    /**
     * Reads a content type operand that must be present.
     *
     * @param <T>   the identity type
     * @param kind  the kind of the type
     * @param field the field name, such as {@code "unitType"}
     * @return the type
     * @throws IOException if the field is missing or its value is not a content id of a type of the kind
     */
    public <T extends ContentType> @NotNull T requireType(@NotNull ContentKind<T> kind, @NotNull String field) throws IOException {
        return this.types.resolve(kind, this.object.getText(field), this.object.getLocation(field));
    }

    /**
     * Reads a region operand by the name of a location of the map.
     *
     * @param field the field name, such as {@code "location"}
     * @return the region, or {@code null} if the object has no such field
     * @throws IOException if the map has no location of the name
     */
    public @Nullable WorldRegion findRegion(@NotNull String field) throws IOException {
        String name = this.object.findText(field);

        if (name == null) {
            return null;
        }

        WorldRegion location = this.requireMapData(StandardMapData.KEY).findLocation(name);

        if (location == null) {
            throw Exceptions.newIOException("{0}: unknown location {1}.", this.object.getLocation(field), name);
        }

        return location;
    }

    /**
     * Reads a region operand that must be present.
     *
     * @param field the field name, such as {@code "location"}
     * @return the region
     * @throws IOException if the field is missing or the map has no location of the name
     */
    public @NotNull WorldRegion requireRegion(@NotNull String field) throws IOException {
        WorldRegion region = this.findRegion(field);

        if (region == null) {
            throw Exceptions.newIOException("{0}: missing location.", this.object.getLocation(field));
        }

        return region;
    }

    /**
     * Reads a variable operand by the name of a variable of the map. The field must be present.
     *
     * @param field the field name, such as {@code "variable"}
     * @return the variable
     * @throws IOException if the field is missing or the map has no variable of the name
     */
    public @NotNull TriggerVariable requireVariable(@NotNull String field) throws IOException {
        String name = this.object.getText(field);
        TriggerVariable variable = this.requireMapData(StandardMapData.KEY).findVariable(name);

        if (variable == null) {
            throw Exceptions.newIOException("{0}: unknown variable {1}.", this.object.getLocation(field), name);
        }

        return variable;
    }

    /**
     * Reads a comparison operand by name.
     *
     * @param field the field name, such as {@code "comparison"}
     * @return the comparison, {@link Comparison#AT_LEAST} if the object has no such field
     * @throws IOException if the name is no comparison
     */
    public @NotNull Comparison getComparison(@NotNull String field) throws IOException {
        String name = this.object.findText(field);

        if (name == null) {
            return Comparison.AT_LEAST;
        }

        Comparison comparison = Comparison.find(name);

        if (comparison == null) {
            throw Exceptions.newIOException("{0}: unknown comparison {1}.", this.object.getLocation(field), name);
        }

        return comparison;
    }

    /**
     * Reads an operation operand by name.
     *
     * @param field the field name, such as {@code "operation"}
     * @return the operation, {@link ValueOperation#SET} if the object has no such field
     * @throws IOException if the name is no operation
     */
    public @NotNull ValueOperation getOperation(@NotNull String field) throws IOException {
        String name = this.object.findText(field);

        if (name == null) {
            return ValueOperation.SET;
        }

        ValueOperation operation = ValueOperation.find(name);

        if (operation == null) {
            throw Exceptions.newIOException("{0}: unknown operation {1}.", this.object.getLocation(field), name);
        }

        return operation;
    }

    /**
     * Reads a number operand.
     *
     * @param field        the field name, such as {@code "amount"}
     * @param defaultValue the value if the object has no such field
     * @return the number
     * @throws IOException if the value is not a number
     */
    public int getInt(@NotNull String field, int defaultValue) throws IOException {
        return this.object.getInt(field, defaultValue);
    }

    /**
     * Reads a text operand.
     *
     * @param field        the field name, such as {@code "text"}
     * @param defaultValue the value if the object has no such field
     * @return the text
     * @throws IOException if the value is not a text
     */
    public @NotNull String getText(@NotNull String field, @NotNull String defaultValue) throws IOException {
        String text = this.object.findText(field);

        return text != null ? text : defaultValue;
    }

    /**
     * Reads the unit filter of the unit conditions and actions: {@code player}, {@code unitType}, {@code unitTag} (the content id of a
     * {@link UnitTag}) and {@code location}, each optional.
     *
     * @return the unit filter
     * @throws IOException if a field is invalid
     */
    public @NotNull TriggerUnitFilter getUnitFilter() throws IOException {
        return new TriggerUnitFilter(this.getPlayer("player"), this.findType(UnitType.KIND, "unitType"), this.findType(UnitTag.KIND, "unitTag"),
                                     this.findRegion("location"));
    }
}
