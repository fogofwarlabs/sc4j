package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleSet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Creates the engine's materials from the standard passes ({@link StandardPass}): the colour layer ({@link #COLOR}), the colour layer in a team
 * colour ({@link #teamColor}), and a body under which a shadow is drawn first, from a shadow layer ({@link #shadowed}) or from the body's
 * silhouette ({@link #silhouetteShadowed}).
 */
public final class StandardMaterials {
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int NO_COVERAGE = 0;

    private static final @NotNull MaterialSlot COLOR_SLOT = new MaterialSlot(LayerRoles.COLOR, true, OPAQUE_WHITE);
    private static final @NotNull MaterialSlot TEAM_MASK_SLOT = new MaterialSlot(LayerRoles.TEAM_MASK, true, NO_COVERAGE);
    private static final @NotNull MaterialSlot SHADOW_SLOT = new MaterialSlot(LayerRoles.SHADOW, true, NO_COVERAGE);

    /**
     * The colour layer, tinted, through the draw's palette for an indexed layer.
     */
    public static final @NotNull SpriteMaterial COLOR = new ComposedMaterial("color", List.of(COLOR_SLOT), List.of(StandardPass.color()), null);

    private static final @NotNull SpriteMaterial LERP_TEAM_COLOR = createTeamColor(TeamColorRule.LERP);
    private static final @NotNull SpriteMaterial MULTIPLY_TEAM_COLOR = createTeamColor(TeamColorRule.MULTIPLY);
    private static final @NotNull SpriteMaterial ADD_TEAM_COLOR = createTeamColor(TeamColorRule.ADD);

    private static final @NotNull SpriteMaterial SHADOWED_COLOR = shadowed(COLOR);
    private static final @NotNull SpriteMaterial SHADOWED_TEAM_COLOR = shadowed(LERP_TEAM_COLOR);

    private static @NotNull SpriteMaterial createTeamColor(@NotNull TeamColorRule rule) {
        return new ComposedMaterial("team-color(" + rule + ")", List.of(COLOR_SLOT, TEAM_MASK_SLOT), List.of(StandardPass.teamColor(rule)), COLOR);
    }

    /**
     * Returns the shared material of the colour layer in a team colour, mixed in by the team mask layer ({@link LayerRoles#TEAM_MASK}); a sheet
     * without a team mask falls back to {@link #COLOR}.
     *
     * @param rule how the mask mixes the team colour in
     * @return the shared material of the rule
     */
    public static @NotNull SpriteMaterial teamColor(@NotNull TeamColorRule rule) {
        return switch (rule) {
            case LERP -> LERP_TEAM_COLOR;
            case MULTIPLY -> MULTIPLY_TEAM_COLOR;
            case ADD -> ADD_TEAM_COLOR;
        };
    }

    /**
     * Creates a material that draws a shadow layer ({@link LayerRoles#SHADOW}, {@link StandardPass#shadow()}) in the shadow stage and then the
     * passes of a body; a sheet without a shadow layer falls back to the body.
     *
     * @param body the material of the body
     * @return the created material
     */
    public static @NotNull SpriteMaterial shadowed(@NotNull SpriteMaterial body) {
        return compose("shadowed(" + body.getName() + ")", SHADOW_SLOT, StandardPass.shadow(), body, body);
    }

    /**
     * Creates a material that draws the body's silhouette ({@link StandardPass#silhouette()}) in the shadow stage and then the passes of the body;
     * it falls back to the silhouette-shadowed fallback of the body.
     *
     * @param body the material of the body
     * @return the created material
     */
    public static @NotNull SpriteMaterial silhouetteShadowed(@NotNull SpriteMaterial body) {
        SpriteMaterial bodyFallback = body.findFallback();
        SpriteMaterial fallback = bodyFallback != null ? silhouetteShadowed(bodyFallback) : null;

        return compose("silhouette-shadowed(" + body.getName() + ")", null, StandardPass.silhouette(), body, fallback);
    }

    private static @NotNull SpriteMaterial compose(@NotNull String name, @Nullable MaterialSlot shadowSlot, @NotNull MaterialPass shadowPass,
                                                   @NotNull SpriteMaterial body, @Nullable SpriteMaterial fallback) {
        List<MaterialSlot> slots = new ArrayList<>(body.getSlots());
        List<MaterialPass> passes = new ArrayList<>();

        if (shadowSlot != null) {
            slots.add(shadowSlot);
        }

        passes.add(shadowPass);
        passes.addAll(body.getPasses());

        return new ComposedMaterial(name, slots, passes, fallback);
    }

    /**
     * Picks the material of a sheet by its roles ({@link MaterialSelector#STANDARD}).
     *
     * @param sheet the sheet
     * @return the shared material
     */
    static @NotNull SpriteMaterial selectStandard(@NotNull SpriteSheet sheet) {
        boolean masked = sheet.hasLayer(LayerRoles.TEAM_MASK);

        if (sheet.hasLayer(LayerRoles.SHADOW)) {
            return masked ? SHADOWED_TEAM_COLOR : SHADOWED_COLOR;
        }

        return masked ? LERP_TEAM_COLOR : COLOR;
    }

    /**
     * Finds the material a canvas draws for a material: the material itself or the first of its fallbacks that the canvas draws
     * ({@link Canvas#supportsMaterial}) and whose required slots have layers.
     *
     * @param material the material
     * @param canvas   the canvas
     * @param roles    the roles that have layers
     * @return the material to draw, or {@code null} if the canvas draws none of the chain
     */
    public static @Nullable SpriteMaterial findDrawn(@NotNull SpriteMaterial material, @NotNull Canvas canvas, @NotNull RoleSet roles) {
        for (SpriteMaterial candidate = material; candidate != null; candidate = candidate.findFallback()) {
            if (canvas.supportsMaterial(candidate) && hasRequiredRoles(candidate, roles)) {
                return candidate;
            }
        }

        return null;
    }

    /**
     * Checks whether the required slots of a material have layers.
     *
     * @param material the material
     * @param roles    the roles that have layers
     * @return {@code true} if every required slot's role has a layer, {@code false} otherwise
     */
    public static boolean hasRequiredRoles(@NotNull SpriteMaterial material, @NotNull RoleSet roles) {
        for (MaterialSlot slot : material.getSlots()) {
            if (slot.isRequired() && !roles.contains(slot.getRole())) {
                return false;
            }
        }

        return true;
    }

    private StandardMaterials() {
    }
}
