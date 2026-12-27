package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Names what one layer of a sprite sheet holds, such as its colour or its team colour mask. Roles are open keys: the engine declares its
 * standard roles ({@link LayerRoles}) and a game declares more the same way, as constants. Roles compare by identity, so a role is created
 * once and shared, never per sheet.
 */
public final class LayerRole {
    private final @NotNull String name;
    private final @NotNull RoleKind kind;

    /**
     * Creates a {@link LayerRole} instance.
     *
     * @param name the name of the role, for diagnostics and the role names of loaders, such as {@code "color"}
     * @param kind what the texels of the role's layers mean
     * @throws IllegalArgumentException if the name is blank
     */
    public LayerRole(@NotNull String name, @NotNull RoleKind kind) {
        if (name.isBlank()) {
            throw Exceptions.newIllegalArgumentException("A layer role needs a name.");
        }

        this.name = name;
        this.kind = kind;
    }

    /**
     * @return the name of the role, for diagnostics and the role names of loaders
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return what the texels of the role's layers mean
     */
    public @NotNull RoleKind getKind() {
        return this.kind;
    }


    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the name of the role.
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
