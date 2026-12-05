package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Holds the keys bound to actions, the value of a {@link KeyBindingSetting}: each bound action, named as the game names it, has one
 * {@link KeyStroke}; an action without a binding is absent. The bindings are immutable; {@link #withBinding} makes a changed copy.
 */
public final class KeyBindings {
    /**
     * The bindings without a bound action.
     */
    public static final @NotNull KeyBindings EMPTY = new KeyBindings(Map.of());

    /**
     * Creates a {@link KeyBindings} instance.
     *
     * @param bindings the key stroke of each bound action, copied in its iteration order
     * @return the created {@link KeyBindings} instance
     */
    public static @NotNull KeyBindings of(@NotNull Map<@NotNull String, @NotNull KeyStroke> bindings) {
        return new KeyBindings(new LinkedHashMap<>(bindings));
    }


    private final @NotNull Map<@NotNull String, @NotNull KeyStroke> bindings;

    private KeyBindings(@NotNull Map<@NotNull String, @NotNull KeyStroke> bindings) {
        this.bindings = Collections.unmodifiableMap(bindings);
    }

    /**
     * @return the key stroke of each bound action, in binding order, unmodifiable
     */
    public @NotNull Map<@NotNull String, @NotNull KeyStroke> getBindings() {
        return this.bindings;
    }


    /**
     * Finds the key stroke bound to an action.
     *
     * @param action the action's name
     * @return the key stroke, or {@code null} if the action is not bound
     */
    public @Nullable KeyStroke find(@NotNull String action) {
        return this.bindings.get(action);
    }

    /**
     * Creates a copy with the binding of one action changed.
     *
     * @param action the action's name
     * @param stroke the key stroke bound to it, or {@code null} to unbind it
     * @return the created {@link KeyBindings} instance
     */
    public @NotNull KeyBindings withBinding(@NotNull String action, @Nullable KeyStroke stroke) {
        Map<String, KeyStroke> changed = new LinkedHashMap<>(this.bindings);

        if (stroke == null) {
            changed.remove(action);
        } else {
            changed.put(action, stroke);
        }

        return new KeyBindings(changed);
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two bindings are equal when they bind the same actions to the same key strokes.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof KeyBindings keyBindings && keyBindings.bindings.equals(this.bindings);
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Returns the hash code of the bindings, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return this.bindings.hashCode();
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the bindings as {@code action=stroke} pairs, for diagnostics.
     */
    @Override
    public @NotNull String toString() {
        return this.bindings.toString();
    }
}
