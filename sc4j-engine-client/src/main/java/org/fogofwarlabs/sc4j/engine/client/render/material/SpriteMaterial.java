package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Says how a sprite is drawn: the layer roles it samples and the passes it draws, in order. A canvas that cannot draw a material
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.Canvas#supportsMaterial}), or a sheet without a layer of a required slot, draws its
 * fallback instead, along the chain of fallbacks. The engine's materials are combined by {@link StandardMaterials}; a mod may implement its own.
 */
public interface SpriteMaterial {
    /**
     * @return the name of the material, for diagnostics
     */
    @NotNull String getName();

    /**
     * @return the layer roles the material samples, unmodifiable
     */
    @NotNull List<@NotNull MaterialSlot> getSlots();

    /**
     * Finds the slot of a layer role. The default searches {@link #getSlots()}.
     *
     * @param role the layer role
     * @return the first slot of the role, or {@code null} if the material does not sample the role
     */
    default @Nullable MaterialSlot findSlot(@NotNull LayerRole role) {
        for (MaterialSlot slot : this.getSlots()) {
            if (slot.getRole() == role) {
                return slot;
            }
        }

        return null;
    }

    /**
     * @return the passes the material draws, in order, unmodifiable
     */
    @NotNull List<@NotNull MaterialPass> getPasses();

    /**
     * @return the roles of the slots, the roles a drawer acquires
     */
    @NotNull RoleSet getRoles();

    /**
     * @return the material drawn instead when this one cannot be drawn, or {@code null} for none
     */
    @Nullable SpriteMaterial findFallback();
}
