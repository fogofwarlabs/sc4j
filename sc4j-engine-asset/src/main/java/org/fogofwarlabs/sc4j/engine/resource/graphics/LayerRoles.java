package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.jetbrains.annotations.NotNull;

/**
 * Declares the engine standard layer roles of sprite sheets. A game declares the roles of its own layers as constants the same way.
 */
public final class LayerRoles {
    /**
     * The colour of the sprite: red, green and blue with straight alpha.
     */
    public static final @NotNull LayerRole COLOR = new LayerRole("color", RoleKind.COLOR);
    /**
     * The strength of the team colour per texel.
     */
    public static final @NotNull LayerRole TEAM_MASK = new LayerRole("team_mask", RoleKind.SCALAR);
    /**
     * The coverage of the sprite's shadow per texel.
     */
    public static final @NotNull LayerRole SHADOW = new LayerRole("shadow", RoleKind.SCALAR);

    private LayerRoles() {
    }
}
