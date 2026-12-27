package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one of the passes every engine canvas draws, on the GPU or the CPU. The colour passes sample the colour layer
 * ({@link LayerRoles#COLOR}), through the draw's palette for an indexed layer, and multiply it with the draw's tint; the shadow passes draw the
 * draw's shadow colour at its shadow offset, with a coverage read from the shadow layer or from the colour layer's alpha.
 */
public final class StandardPass implements MaterialPass {
    /**
     * Names what a standard pass draws.
     */
    public enum Kind {
        /**
         * The colour layer.
         */
        COLOR,
        /**
         * The colour layer with the team colour mixed in by the team mask layer ({@link LayerRoles#TEAM_MASK}) and a {@link TeamColorRule}.
         */
        TEAM_COLOR,
        /**
         * The shadow colour, its coverage the red channel of the shadow layer ({@link LayerRoles#SHADOW}) after its swizzle.
         */
        SHADOW,
        /**
         * The shadow colour, its coverage the colour layer's alpha.
         */
        SILHOUETTE
    }

    private static final @NotNull StandardPass COLOR = new StandardPass(Kind.COLOR, null, DrawStage.BODY, BlendMode.ALPHA_COVERAGE);
    private static final @NotNull StandardPass LERP_TEAM_COLOR = new StandardPass(Kind.TEAM_COLOR, TeamColorRule.LERP, DrawStage.BODY,
                                                                                  BlendMode.ALPHA_COVERAGE);
    private static final @NotNull StandardPass MULTIPLY_TEAM_COLOR = new StandardPass(Kind.TEAM_COLOR, TeamColorRule.MULTIPLY, DrawStage.BODY,
                                                                                      BlendMode.ALPHA_COVERAGE);
    private static final @NotNull StandardPass ADD_TEAM_COLOR = new StandardPass(Kind.TEAM_COLOR, TeamColorRule.ADD, DrawStage.BODY,
                                                                                 BlendMode.PREMULTIPLIED);
    private static final @NotNull StandardPass SHADOW = new StandardPass(Kind.SHADOW, null, DrawStage.SHADOW, BlendMode.ALPHA_COVERAGE);
    private static final @NotNull StandardPass SILHOUETTE = new StandardPass(Kind.SILHOUETTE, null, DrawStage.SHADOW, BlendMode.ALPHA_COVERAGE);

    /**
     * Returns the shared pass of the colour layer, in the {@link DrawStage#BODY} stage.
     *
     * @return the shared pass
     */
    public static @NotNull StandardPass color() {
        return COLOR;
    }

    /**
     * Returns the shared pass of the colour layer in a team colour, in the {@link DrawStage#BODY} stage; {@link TeamColorRule#ADD} blends
     * {@link BlendMode#PREMULTIPLIED}.
     *
     * @param rule how the mask mixes the team colour in
     * @return the shared pass of the rule
     */
    public static @NotNull StandardPass teamColor(@NotNull TeamColorRule rule) {
        return switch (rule) {
            case LERP -> LERP_TEAM_COLOR;
            case MULTIPLY -> MULTIPLY_TEAM_COLOR;
            case ADD -> ADD_TEAM_COLOR;
        };
    }

    /**
     * Returns the shared pass of the shadow layer's coverage in the shadow colour, in the {@link DrawStage#SHADOW} stage.
     *
     * @return the shared pass
     */
    public static @NotNull StandardPass shadow() {
        return SHADOW;
    }

    /**
     * Returns the shared pass of the colour layer's alpha as coverage in the shadow colour, in the {@link DrawStage#SHADOW} stage.
     *
     * @return the shared pass
     */
    public static @NotNull StandardPass silhouette() {
        return SILHOUETTE;
    }


    private final @NotNull Kind kind;
    private final @Nullable TeamColorRule rule;

    private final @NotNull DrawStage stage;
    private final @NotNull BlendMode blendMode;

    private StandardPass(@NotNull Kind kind, @Nullable TeamColorRule rule, @NotNull DrawStage stage, @NotNull BlendMode blendMode) {
        this.kind = kind;
        this.rule = rule;

        this.stage     = stage;
        this.blendMode = blendMode;
    }

    /**
     * @return what the pass draws
     */
    public @NotNull Kind getKind() {
        return this.kind;
    }

    /**
     * @return how the mask mixes the team colour in, or {@code null} for a pass of another kind than {@link Kind#TEAM_COLOR}
     */
    public @Nullable TeamColorRule findTeamColorRule() {
        return this.rule;
    }

    /**
     * @return the stage the pass is drawn in
     */
    @Override
    public @NotNull DrawStage getStage() {
        return this.stage;
    }

    /**
     * @return how the pass combines with what is drawn below
     */
    @Override
    public @NotNull BlendMode getBlendMode() {
        return this.blendMode;
    }

    /**
     * @return the kind of the pass, with its team colour rule
     */
    @Override
    public @NotNull String toString() {
        return this.rule != null ? this.kind + "(" + this.rule + ")" : this.kind.toString();
    }
}
