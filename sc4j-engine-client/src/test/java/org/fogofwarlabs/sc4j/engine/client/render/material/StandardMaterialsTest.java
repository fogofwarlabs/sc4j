package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the standard materials: their passes and stages, the selection by the sheet's layers, and the walk along the fallbacks by the
 * canvas's support and the present roles.
 */
final class StandardMaterialsTest {
    private static @NotNull SpriteSheet createSheet(boolean masked, boolean shadowed) {
        SpriteLayout layout = new SpriteLayout.Builder(1, 1, 1, 1).addFrame(new SpriteFrame(0, 0, 1, 1, 0, 0)).build();
        List<SheetLayer> layers = new ArrayList<>();

        layers.add(SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(1, 1, new int[1])));

        if (masked) {
            layers.add(SheetLayer.of(LayerRoles.TEAM_MASK, PixelStorage.ofAlpha(1, 1, new byte[1])));
        }

        if (shadowed) {
            layers.add(SheetLayer.of(LayerRoles.SHADOW, PixelStorage.ofAlpha(1, 1, new byte[1])));
        }

        return new SpriteSheet(layout, layers);
    }

    @Test
    void shadowed_should_draw_the_shadow_pass_first_in_the_shadow_stage() {
        SpriteMaterial body = StandardMaterials.teamColor(TeamColorRule.ADD);
        SpriteMaterial shadowed = StandardMaterials.shadowed(body);
        SpriteMaterial silhouette = StandardMaterials.silhouetteShadowed(body);

        Assertions.assertEquals(DrawStage.SHADOW, shadowed.getPasses().getFirst().getStage());
        Assertions.assertEquals(DrawStage.BODY, shadowed.getPasses().getLast().getStage());
        Assertions.assertSame(body, shadowed.findFallback());
        Assertions.assertTrue(shadowed.getRoles().contains(LayerRoles.SHADOW));
        Assertions.assertEquals(StandardPass.silhouette(), silhouette.getPasses().getFirst());
        Assertions.assertFalse(silhouette.getRoles().contains(LayerRoles.SHADOW), "a silhouette needs no shadow layer");
        Assertions.assertEquals(TeamColorRule.ADD, ((StandardPass) body.getPasses().getFirst()).findTeamColorRule());
    }

    @Test
    void standard_selector_should_pick_by_the_layers_of_the_sheet() {
        Assertions.assertSame(StandardMaterials.COLOR, MaterialSelector.STANDARD.select(createSheet(false, false)));
        Assertions.assertSame(StandardMaterials.teamColor(TeamColorRule.LERP), MaterialSelector.STANDARD.select(createSheet(true, false)));
        Assertions.assertTrue(MaterialSelector.STANDARD.select(createSheet(true, true)).getRoles().contains(LayerRoles.SHADOW));
    }

    @Test
    void find_drawn_should_walk_the_fallbacks_by_support_and_present_roles() {
        SpriteMaterial shadowed = StandardMaterials.shadowed(StandardMaterials.teamColor(TeamColorRule.LERP));
        ImageCanvas canvas = new ImageCanvas(1, 1);
        RoleSet colorOnly = RoleSet.of(LayerRoles.COLOR);
        RoleSet masked = RoleSet.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK);
        RoleSet all = RoleSet.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK, LayerRoles.SHADOW);

        Assertions.assertSame(shadowed, StandardMaterials.findDrawn(shadowed, canvas, all));
        Assertions.assertSame(StandardMaterials.teamColor(TeamColorRule.LERP), StandardMaterials.findDrawn(shadowed, canvas, masked));
        Assertions.assertSame(StandardMaterials.COLOR, StandardMaterials.findDrawn(shadowed, canvas, colorOnly));
        Assertions.assertNull(StandardMaterials.findDrawn(shadowed, canvas, RoleSet.of(LayerRoles.TEAM_MASK)), "no colour layer");
        Assertions.assertFalse(StandardMaterials.hasRequiredRoles(StandardMaterials.COLOR, RoleSet.of(LayerRoles.SHADOW)));
    }
}
