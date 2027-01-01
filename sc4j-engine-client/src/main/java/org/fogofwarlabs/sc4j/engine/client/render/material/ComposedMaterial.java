package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds a material of the engine's standard passes ({@link StandardMaterials}).
 */
final class ComposedMaterial implements SpriteMaterial {
    private final @NotNull String name;
    private final @NotNull List<@NotNull MaterialSlot> slots;
    private final @NotNull List<@NotNull MaterialPass> passes;
    private final @Nullable SpriteMaterial fallback;

    private final @NotNull RoleSet roles;

    /**
     * Creates a {@link ComposedMaterial} instance.
     *
     * @param name     the name of the material
     * @param slots    the slots, copied
     * @param passes   the passes in order, copied
     * @param fallback the material drawn instead, or {@code null} for none
     */
    ComposedMaterial(@NotNull String name, @NotNull List<@NotNull MaterialSlot> slots, @NotNull List<@NotNull MaterialPass> passes,
                     @Nullable SpriteMaterial fallback) {
        LayerRole[] slotRoles = new LayerRole[slots.size()];

        for (int index = 0; index < slotRoles.length; index++) {
            slotRoles[index] = slots.get(index).getRole();
        }

        this.name     = name;
        this.slots    = List.copyOf(slots);
        this.passes   = List.copyOf(passes);
        this.fallback = fallback;

        this.roles = RoleSet.of(slotRoles);
    }

    /**
     * @return the name of the material, for diagnostics
     */
    @Override
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the layer roles the material samples, unmodifiable
     */
    @Override
    public @NotNull List<@NotNull MaterialSlot> getSlots() {
        return this.slots;
    }

    /**
     * @return the passes the material draws, in order, unmodifiable
     */
    @Override
    public @NotNull List<@NotNull MaterialPass> getPasses() {
        return this.passes;
    }

    /**
     * @return the roles of the slots, the roles a drawer acquires
     */
    @Override
    public @NotNull RoleSet getRoles() {
        return this.roles;
    }

    /**
     * @return the material drawn instead when this one cannot be drawn, or {@code null} for none
     */
    @Override
    public @Nullable SpriteMaterial findFallback() {
        return this.fallback;
    }

    /**
     * @return the name of the material
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
