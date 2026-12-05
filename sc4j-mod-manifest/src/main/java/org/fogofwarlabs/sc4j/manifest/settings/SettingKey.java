package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Names one setting together with the Java type of its value, so that a value is read and written typed
 * ({@link org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues#get}). Each {@link SettingDefinition} has one key; a mod that reads a
 * setting of its manifest makes the same key with {@link #of}, a list setting's key with {@link #ofList}. Two keys are equal when their name,
 * value type and element type are.
 *
 * @param <T> the Java type of the setting's value
 */
public final class SettingKey<T> {
    /**
     * Creates a {@link SettingKey} instance.
     * <p>
     * The value type of a setting type is {@link java.nio.file.Path} for {@code directory} and {@code file}, {@link String} for {@code choice}
     * and {@code string}, {@link Boolean} for {@code boolean}, {@link Integer} for {@code integer}, {@link Double} for {@code decimal}, the
     * enumeration for {@code enum}, {@link KeyBindings} for {@code keyBindings}, {@link IntegerPair} for {@code pair} and {@link DecimalPair} for
     * {@code decimalPair}.
     *
     * @param <T>       the Java type of the value
     * @param name      the name of the setting, its {@code key} in the manifest and in the settings value file
     * @param valueType the Java type of the value
     * @return the created {@link SettingKey} instance
     */
    public static <T> @NotNull SettingKey<T> of(@NotNull String name, @NotNull Class<T> valueType) {
        return new SettingKey<>(name, valueType, null);
    }

    /**
     * Creates a {@link SettingKey} instance of a {@code list} setting.
     *
     * @param <E>         the Java type of the list's elements
     * @param name        the name of the setting, its key in the settings value file
     * @param elementType the Java type of the list's elements
     * @return the created {@link SettingKey} instance, whose value type is {@link List}
     */
    @SuppressWarnings("unchecked")
    public static <E> @NotNull SettingKey<List<E>> ofList(@NotNull String name, @NotNull Class<E> elementType) {
        Class<List<E>> listType = (Class<List<E>>) (Class<?>) List.class;

        return new SettingKey<>(name, listType, elementType);
    }


    private final @NotNull String name;
    private final @NotNull Class<T> valueType;
    private final @Nullable Class<?> elementType;

    private SettingKey(@NotNull String name, @NotNull Class<T> valueType, @Nullable Class<?> elementType) {
        this.name        = name;
        this.valueType   = valueType;
        this.elementType = elementType;
    }

    /**
     * @return the name of the setting, its {@code key} in the manifest and in the settings value file
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the Java type of the setting's value
     */
    public @NotNull Class<T> getValueType() {
        return this.valueType;
    }

    /**
     * @return the Java type of the elements of a list setting's value, or {@code null} for a setting of another type
     */
    public @Nullable Class<?> getElementType() {
        return this.elementType;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two keys are equal when their name, value type and element type are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof SettingKey<?> key && key.name.equals(this.name) && key.valueType == this.valueType &&
               key.elementType == this.elementType;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the name, the value type and the element type, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.name, this.valueType, this.elementType);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the name of the setting.
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
