package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.jetbrains.annotations.NotNull;

/**
 * Holds one layer role a {@link SpriteMaterial} samples: whether the material needs it, and the colour an optional slot samples when the sheet
 * has no layer of the role.
 */
public final class MaterialSlot {
    private final @NotNull LayerRole role;
    private final boolean required;
    private final int defaultArgb;

    /**
     * Creates a {@link MaterialSlot} instance.
     *
     * @param role        the layer role
     * @param required    whether a sheet without a layer of the role cannot be drawn with the material
     * @param defaultArgb the colour, packed {@code 0xAARRGGBB}, an optional slot samples when the sheet has no layer of the role
     */
    public MaterialSlot(@NotNull LayerRole role, boolean required, int defaultArgb) {
        this.role        = role;
        this.required    = required;
        this.defaultArgb = defaultArgb;
    }

    /**
     * @return the layer role
     */
    public @NotNull LayerRole getRole() {
        return this.role;
    }

    /**
     * @return {@code true} if a sheet without a layer of the role cannot be drawn with the material, {@code false} otherwise
     */
    public boolean isRequired() {
        return this.required;
    }

    /**
     * @return the colour, packed {@code 0xAARRGGBB}, an optional slot samples when the sheet has no layer of the role
     */
    public int getDefaultArgb() {
        return this.defaultArgb;
    }

    /**
     * @return the role name, with {@code ?} for an optional slot
     */
    @Override
    public @NotNull String toString() {
        return this.required ? this.role.getName() : this.role.getName() + "?";
    }
}
