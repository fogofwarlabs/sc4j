package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.TextWidget;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * Declares one typed property of dialog controls: its name in dialog files, the class of its values and the codec that reads a value from a
 * parsed JSON value. A control kind declares the properties it reads ({@link ControlKind}); a definition holds the values of its kind's
 * properties ({@link ControlDefinition#find}). A game declares its own properties once, as constants, for example the flags of its native
 * controls; the engine's are in {@link ControlProperties}. Properties compare by identity.
 *
 * @param <T> the value type
 */
public final class ControlProperty<T> {
    /**
     * The pattern of a property name: letters, digits, {@code _}, {@code -}, {@code .} and {@code :}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.:-]+");

    /**
     * Reads a value of a property from a parsed JSON value ({@code Boolean}, {@code Long}, {@code String}, {@code List} or {@code Map}).
     *
     * @param <T> the value type
     */
    @FunctionalInterface
    public interface Codec<T> {
        /**
         * Reads a value.
         *
         * @param value    the parsed JSON value
         * @param location the location of the value, for diagnostics
         * @return the value
         * @throws IOException if the JSON value is not a value of the property
         */
        @NotNull T read(@NotNull Object value, @NotNull String location) throws IOException;
    }

    /**
     * Creates a {@link ControlProperty} instance of a flag, {@code true} or {@code false} in files.
     *
     * @param name the name in dialog files
     * @return the created {@link ControlProperty} instance
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public static @NotNull ControlProperty<Boolean> ofBoolean(@NotNull String name) {
        return new ControlProperty<>(name, Boolean.class, ControlProperty::readBoolean);
    }

    /**
     * Creates a {@link ControlProperty} instance of an {@code int}, an integer in files.
     *
     * @param name the name in dialog files
     * @return the created {@link ControlProperty} instance
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public static @NotNull ControlProperty<Integer> ofInt(@NotNull String name) {
        return new ControlProperty<>(name, Integer.class, JsonObjectReader::toInt);
    }

    /**
     * Creates a {@link ControlProperty} instance of a text, a string in files.
     *
     * @param name the name in dialog files
     * @return the created {@link ControlProperty} instance
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public static @NotNull ControlProperty<String> ofText(@NotNull String name) {
        return new ControlProperty<>(name, String.class, JsonObjectReader::toText);
    }

    /**
     * Creates a {@link ControlProperty} instance of one character as its code point, a string of one character in files.
     *
     * @param name the name in dialog files
     * @return the created {@link ControlProperty} instance
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public static @NotNull ControlProperty<Integer> ofCharacter(@NotNull String name) {
        return new ControlProperty<>(name, Integer.class, ControlProperty::readCharacter);
    }

    /**
     * Creates a {@link ControlProperty} instance of a hotkey, a string of one Latin letter, in either case, or digit in files
     * ({@link TextWidget#findHotkey}).
     *
     * @param name the name in dialog files
     * @return the created {@link ControlProperty} instance
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public static @NotNull ControlProperty<Key> ofHotkey(@NotNull String name) {
        return new ControlProperty<>(name, Key.class, ControlProperty::readHotkey);
    }

    /**
     * Creates a {@link ControlProperty} instance of any value class with its own codec, for example a game's set of native flags.
     *
     * @param <T>   the value type
     * @param name  the name in dialog files
     * @param type  the class of the values
     * @param codec the reader of a value from a parsed JSON value
     * @return the created {@link ControlProperty} instance
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public static <T> @NotNull ControlProperty<T> of(@NotNull String name, @NotNull Class<T> type, @NotNull Codec<T> codec) {
        return new ControlProperty<>(name, type, codec);
    }

    private static @NotNull Boolean readBoolean(@NotNull Object value, @NotNull String location) throws IOException {
        if (!(value instanceof Boolean flag)) {
            throw Exceptions.newIOException("{0}: expected true or false, found {1}.", location, value);
        }

        return flag;
    }

    private static @NotNull Integer readCharacter(@NotNull Object value, @NotNull String location) throws IOException {
        String text = JsonObjectReader.toText(value, location);

        if (text.isEmpty() || text.codePointCount(0, text.length()) != 1) {
            throw Exceptions.newIOException("{0}: expected one character, found {1}.", location, text);
        }

        return text.codePointAt(0);
    }

    private static @NotNull Key readHotkey(@NotNull Object value, @NotNull String location) throws IOException {
        Key hotkey = TextWidget.findHotkey(readCharacter(value, location));

        if (hotkey == null) {
            throw Exceptions.newIOException("{0}: expected a letter or a digit, found {1}.", location, value);
        }

        return hotkey;
    }


    private final @NotNull String name;
    private final @NotNull Class<T> type;
    private final @NotNull Codec<T> codec;

    private ControlProperty(@NotNull String name, @NotNull Class<T> type, @NotNull Codec<T> codec) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid control property name: {0}", name);
        }

        this.name  = name;
        this.type  = type;
        this.codec = codec;
    }

    /**
     * @return the name in dialog files and in diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the class of the values
     */
    public @NotNull Class<T> getType() {
        return this.type;
    }


    /**
     * Reads a value of the property from a parsed JSON value.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @return the value
     * @throws IOException if the JSON value is not a value of the property
     */
    public @NotNull T read(@NotNull Object value, @NotNull String location) throws IOException {
        return this.codec.read(value, location);
    }

    /**
     * @return the property name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
