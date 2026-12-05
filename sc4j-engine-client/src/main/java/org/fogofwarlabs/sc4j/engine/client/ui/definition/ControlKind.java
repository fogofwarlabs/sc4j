package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Declares one kind of dialog control: its name in dialog files, the properties its widgets read beside the common ones
 * ({@link ControlProperties#COMMON}) and optionally the {@link WidgetFactory} that creates its widget. Kinds are open: the engine declares its own
 * ({@link ControlKinds}) and a game declares its kinds, for example an animation control, and registers them in a {@link ControlKindRegistry}.
 * Kinds compare by identity.
 * <p>
 * A kind without a factory is data only, for example a constant of a game's data module that reads dialog files without building widgets; the
 * client binds its factory later in a {@link WidgetFactoryRegistry}, which also replaces the factory of a kind that declares one.
 */
public final class ControlKind {
    /**
     * The pattern of a kind name: letters, digits, {@code _}, {@code -}, {@code .} and {@code :}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.:-]+");

    private static @Nullable ControlProperty<?> findByName(@NotNull List<@NotNull ControlProperty<?>> properties, @NotNull String name) {
        for (ControlProperty<?> property : properties) {
            if (property.getName().equals(name)) {
                return property;
            }
        }

        return null;
    }


    private final @NotNull String name;
    private final @NotNull List<@NotNull ControlProperty<?>> properties;
    private final @Nullable WidgetFactory factory;

    /**
     * Creates a {@link ControlKind} instance without a widget factory: the client binds one in a {@link WidgetFactoryRegistry}.
     *
     * @param name       the name in dialog files and in diagnostics
     * @param properties the properties its widgets read beside the common ones, copied
     * @throws IllegalArgumentException if the name is not a valid kind name, or two properties, or a property and a common one, share a name
     */
    public ControlKind(@NotNull String name, @NotNull List<@NotNull ControlProperty<?>> properties) {
        this(name, properties, null);
    }

    /**
     * Creates a {@link ControlKind} instance.
     *
     * @param name       the name in dialog files and in diagnostics
     * @param properties the properties its widgets read beside the common ones, copied
     * @param factory    the factory of its widgets, or {@code null} for a kind whose client binds the factory in a {@link WidgetFactoryRegistry}
     * @throws IllegalArgumentException if the name is not a valid kind name, or two properties, or a property and a common one, share a name
     */
    public ControlKind(@NotNull String name, @NotNull List<@NotNull ControlProperty<?>> properties, @Nullable WidgetFactory factory) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid control kind name: {0}", name);
        }

        for (int index = 0; index < properties.size(); index++) {
            String propertyName = properties.get(index).getName();

            if (findByName(ControlProperties.COMMON, propertyName) != null || findByName(properties.subList(0, index), propertyName) != null) {
                throw Exceptions.newIllegalArgumentException("The control kind {0} declares the property {1} twice.", name, propertyName);
            }
        }

        this.name       = name;
        this.properties = List.copyOf(properties);
        this.factory    = factory;
    }

    /**
     * @return the name in dialog files and in diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the properties its widgets read beside the common ones, in their declared order, unmodifiable
     */
    public @NotNull List<@NotNull ControlProperty<?>> getProperties() {
        return this.properties;
    }

    /**
     * @return the factory of its widgets the kind declares, or {@code null} for a kind whose client binds the factory
     */
    public @Nullable WidgetFactory getFactory() {
        return this.factory;
    }


    /**
     * Checks whether a definition of this kind may hold a property.
     *
     * @param property the property
     * @return {@code true} if the property is a common one or one of the kind's, {@code false} otherwise
     */
    public boolean declares(@NotNull ControlProperty<?> property) {
        return ControlProperties.COMMON.contains(property) || this.properties.contains(property);
    }

    /**
     * Finds a property a definition of this kind may hold by its name in dialog files, for a format that reads properties by name.
     *
     * @param name the name
     * @return the common property or the kind's property with the name, or {@code null} if the kind declares none
     */
    public @Nullable ControlProperty<?> findProperty(@NotNull String name) {
        ControlProperty<?> common = findByName(ControlProperties.COMMON, name);

        return common != null ? common : findByName(this.properties, name);
    }

    /**
     * @return the kind name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
