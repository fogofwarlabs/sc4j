package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Reads the fields of one condition or action object of a map's triggers in the engine map format: the object handed to a
 * {@link JsonConditionReader} or {@link JsonActionReader}. Besides the raw object ({@link #getObject()}) it reads the operand forms the
 * engine conditions and actions share, so a game's own reader reads them the same way:
 * <ul>
 *     <li>players: {@code "current"} (the default) or a slot index ({@link #getPlayer});</li>
 *     <li>content types by content id, such as {@code "my-mod:footman"} or {@code "sc4j:structure"} ({@link #findType});</li>
 *     <li>regions by the name of a location of the map ({@link #findRegion});</li>
 *     <li>comparisons by name, {@code "at-least"} (the default), {@code "at-most"} or {@code "exactly"} ({@link #getComparison});</li>
 *     <li>the unit filter of the unit conditions and actions: {@code player}, {@code unitType}, {@code unitTag}, {@code location}
 *     ({@link #getUnitFilter}).</li>
 * </ul>
 * Every violation is an {@link IOException} whose message names the file and the field path.
 */
public final class JsonTriggerFields {
    /**
     * The value of a player operand that names the player whose triggers run.
     */
    private static final @NotNull String CURRENT_PLAYER = "current";

    private final @NotNull JsonObjectReader object;
    private final @NotNull PropertyReadContext types;
    private final @NotNull List<@NotNull RectangleRegion> locations;

    /**
     * Creates a {@link JsonTriggerFields} instance over one condition or action object; the map loader creates one per object.
     *
     * @param object    the condition or action object
     * @param types     resolves the content ids the object names
     * @param locations the named locations of the map
     */
    public JsonTriggerFields(@NotNull JsonObjectReader object, @NotNull PropertyReadContext types, @NotNull List<@NotNull RectangleRegion> locations) {
        this.object    = object;
        this.types     = types;
        this.locations = locations;
    }

    /**
     * @return the condition or action object, for the fields of a game's own condition or action
     */
    public @NotNull JsonObjectReader getObject() {
        return this.object;
    }


    /**
     * Reads a player operand: {@code "current"} or no field for the player whose triggers run, or a slot index.
     *
     * @param field the field name, such as {@code "player"}
     * @return the player selector
     * @throws IOException if the value is neither {@code "current"} nor a slot index of {@code 0} or more
     */
    public @NotNull PlayerSelector getPlayer(@NotNull String field) throws IOException {
        Object value = this.object.get(field);

        if (value == null || CURRENT_PLAYER.equals(value)) {
            return PlayerSelector.CURRENT;
        }

        int slot = JsonObjectReader.toInt(value, this.object.getLocation(field));

        if (slot < 0) {
            throw Exceptions.newIOException("{0}: invalid player slot {1}.", this.object.getLocation(field), slot);
        }

        return PlayerSelector.ofSlot(slot);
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

        for (RectangleRegion location : this.locations) {
            if (location.getName().equals(name)) {
                return location;
            }
        }

        throw Exceptions.newIOException("{0}: unknown location {1}.", this.object.getLocation(field), name);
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
