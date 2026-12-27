package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Holds the layer roles that a reader of a sprite sheet asks for together, such as the roles a material draws. Two sets are equal when they
 * hold the same role instances, in any order, so a set serves as a key.
 */
public final class RoleSet {
    /**
     * Creates a {@link RoleSet} instance.
     *
     * @param roles the roles, each once
     * @return the created {@link RoleSet} instance, which lists the roles in the given order
     * @throws IllegalArgumentException if a role is given twice
     */
    public static @NotNull RoleSet of(@NotNull LayerRole @NotNull ... roles) {
        Set<LayerRole> set = new LinkedHashSet<>(roles.length);

        for (LayerRole role : roles) {
            if (!set.add(role)) {
                throw Exceptions.newIllegalArgumentException("The role {0} is given twice.", role);
            }
        }

        return new RoleSet(Collections.unmodifiableSet(set));
    }


    private final @NotNull Set<@NotNull LayerRole> roles;

    private RoleSet(@NotNull Set<@NotNull LayerRole> roles) {
        this.roles = roles;
    }

    /**
     * @return the roles of the set in the order they were given, unmodifiable
     */
    public @NotNull Set<@NotNull LayerRole> getRoles() {
        return this.roles;
    }


    /**
     * Checks whether the set holds a role.
     *
     * @param role the role
     * @return {@code true} if the set holds the role, {@code false} otherwise
     */
    public boolean contains(@NotNull LayerRole role) {
        return this.roles.contains(role);
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two sets are equal when they hold the same role instances, in any order.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof RoleSet set && this.roles.equals(set.roles);
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Returns the hash code of the roles, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return this.roles.hashCode();
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the names of the roles in order.
     */
    @Override
    public @NotNull String toString() {
        return this.roles.toString();
    }
}
