package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;

/**
 * Picks the material a sprite sheet is drawn with, for drawers that draw sheets of many kinds such as the engine's sprite layers.
 */
@FunctionalInterface
public interface MaterialSelector {
    /**
     * Picks by the roles the sheet has: {@link StandardMaterials#teamColor} with {@link TeamColorRule#LERP} for a sheet with a team mask
     * ({@link LayerRoles#TEAM_MASK}), else {@link StandardMaterials#COLOR}; with a shadow layer ({@link LayerRoles#SHADOW}) the material is
     * {@link StandardMaterials#shadowed} by it. The picked materials are shared.
     */
    @NotNull MaterialSelector STANDARD = StandardMaterials::selectStandard;


    /**
     * Picks the material of a sheet.
     *
     * @param sheet the sheet
     * @return the material
     */
    @NotNull SpriteMaterial select(@NotNull SpriteSheet sheet);
}
