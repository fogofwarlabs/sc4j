package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Binds control kinds to the widget factories the {@link DialogBuilder} creates widgets with. A kind without a binding uses the factory it
 * declares; a binding replaces it. Kinds compare by identity.
 */
public final class WidgetFactoryRegistry {
    private final @NotNull Map<@NotNull ControlKind, @NotNull WidgetFactory> factories;

    /**
     * Creates a {@link WidgetFactoryRegistry} instance without bindings.
     */
    public WidgetFactoryRegistry() {
        this.factories = new IdentityHashMap<>();
    }


    /**
     * Binds a kind to a widget factory, replacing the factory the kind declares.
     *
     * @param kind    the kind
     * @param factory the factory of its widgets
     * @throws IllegalArgumentException if the kind is bound already
     */
    public void bind(@NotNull ControlKind kind, @NotNull WidgetFactory factory) {
        if (this.factories.putIfAbsent(kind, factory) != null) {
            throw Exceptions.newIllegalArgumentException("The control kind {0} is bound to a widget factory already.", kind.getName());
        }
    }

    /**
     * Finds the widget factory of a kind.
     *
     * @param kind the kind
     * @return the bound factory, else the factory the kind declares, or {@code null} if the kind has neither
     */
    public @Nullable WidgetFactory find(@NotNull ControlKind kind) {
        WidgetFactory bound = this.factories.get(kind);

        return bound != null ? bound : kind.findFactory();
    }

    /**
     * Returns the widget factory of a kind.
     *
     * @param kind the kind
     * @return the bound factory, else the factory the kind declares
     * @throws IllegalStateException if the kind has neither
     */
    public @NotNull WidgetFactory require(@NotNull ControlKind kind) {
        WidgetFactory factory = this.find(kind);

        if (factory == null) {
            throw Exceptions.newIllegalStateException("No widget factory is bound to the control kind {0}.", kind.getName());
        }

        return factory;
    }
}
