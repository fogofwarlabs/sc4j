package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the control kinds a dialog format resolves by name: the engine's kinds ({@link #createStandard}) and the kinds a game registers, for
 * example its animation control. A game builds its dialogs with a registry of its own; nothing global holds kinds.
 */
public final class ControlKindRegistry {
    /**
     * Creates a {@link ControlKindRegistry} instance with the engine kinds ({@link ControlKinds#ENGINE_KINDS}).
     *
     * @return the created {@link ControlKindRegistry} instance
     */
    public static @NotNull ControlKindRegistry createStandard() {
        ControlKindRegistry registry = new ControlKindRegistry();

        for (ControlKind kind : ControlKinds.ENGINE_KINDS) {
            registry.register(kind);
        }

        return registry;
    }


    private final @NotNull Map<@NotNull String, @NotNull ControlKind> kinds;

    /**
     * Creates an empty {@link ControlKindRegistry} instance, for a game that uses none of the engine kinds.
     */
    public ControlKindRegistry() {
        this.kinds = new LinkedHashMap<>();
    }

    /**
     * @return the registered kinds in registration order
     */
    public @NotNull List<@NotNull ControlKind> getKinds() {
        return new ArrayList<>(this.kinds.values());
    }


    /**
     * Registers a kind.
     *
     * @param kind the kind
     * @throws IllegalArgumentException if a kind with its name is registered already
     */
    public void register(@NotNull ControlKind kind) {
        if (this.kinds.putIfAbsent(kind.getName(), kind) != null) {
            throw Exceptions.newIllegalArgumentException("A control kind named {0} is registered already.", kind.getName());
        }
    }

    /**
     * Finds a kind by its name.
     *
     * @param name the name
     * @return the kind, or {@code null} if none has the name
     */
    public @Nullable ControlKind find(@NotNull String name) {
        return this.kinds.get(name);
    }
}
