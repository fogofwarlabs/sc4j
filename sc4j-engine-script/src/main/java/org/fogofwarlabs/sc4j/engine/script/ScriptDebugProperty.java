package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents a property of an object that a {@link ScriptDebugger} lists: its name, its attributes, and its value or its getter and setter.
 */
public final class ScriptDebugProperty {
    private final @NotNull String name;
    private final boolean symbol;
    private final boolean own;

    private final boolean enumerable;
    private final boolean configurable;
    private final boolean writable;

    private final @Nullable ScriptDebugValue value;
    private final @Nullable ScriptDebugValue getter;
    private final @Nullable ScriptDebugValue setter;

    /**
     * Creates a {@link ScriptDebugProperty} instance.
     *
     * @param name         the name, the description of a symbol key
     * @param symbol       {@code true} if the key is a symbol
     * @param own          {@code true} if the object has the property itself, {@code false} if a prototype has it
     * @param enumerable   {@code true} if the property is enumerable
     * @param configurable {@code true} if the property is configurable
     * @param writable     {@code true} if the data property is writable
     * @param value        the value of a data property, {@code null} for an accessor
     * @param getter       the getter of an accessor, {@code null} for a data property
     * @param setter       the setter of an accessor, {@code null} for a data property
     */
    ScriptDebugProperty(@NotNull String name, boolean symbol, boolean own,
                        boolean enumerable, boolean configurable, boolean writable,
                        @Nullable ScriptDebugValue value, @Nullable ScriptDebugValue getter, @Nullable ScriptDebugValue setter) {
        this.name   = name;
        this.symbol = symbol;
        this.own    = own;

        this.enumerable   = enumerable;
        this.configurable = configurable;
        this.writable     = writable;

        this.value  = value;
        this.getter = getter;
        this.setter = setter;
    }

    /**
     * @return the name of the property, the description of a symbol key
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if the key is a symbol, {@code false} otherwise
     */
    public boolean isSymbol() {
        return this.symbol;
    }

    /**
     * @return {@code true} if the object has the property itself, {@code false} otherwise
     */
    public boolean isOwn() {
        return this.own;
    }

    /**
     * @return {@code true} if the property is enumerable, {@code false} otherwise
     */
    public boolean isEnumerable() {
        return this.enumerable;
    }

    /**
     * @return {@code true} if the property is configurable, {@code false} otherwise
     */
    public boolean isConfigurable() {
        return this.configurable;
    }

    /**
     * @return {@code true} if the property is a writable data property, {@code false} otherwise
     */
    public boolean isWritable() {
        return this.writable;
    }

    /**
     * @return {@code true} if the property is an accessor, {@code false} otherwise
     */
    public boolean isAccessor() {
        return this.value == null;
    }

    /**
     * @return the value of a data property, {@code null} for an accessor
     */
    public @Nullable ScriptDebugValue findValue() {
        return this.value;
    }

    /**
     * @return the getter of an accessor, {@code null} for a data property
     */
    public @Nullable ScriptDebugValue findGetter() {
        return this.getter;
    }

    /**
     * @return the setter of an accessor, {@code null} for a data property
     */
    public @Nullable ScriptDebugValue findSetter() {
        return this.setter;
    }
}
