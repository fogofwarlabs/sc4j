package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.jetbrains.annotations.NotNull;

/**
 * Draws a sprite's quad once for a {@link SpriteMaterial}, in a stage and with a blend mode. The passes are the engine's standard passes
 * ({@link StandardPass}), which every engine canvas draws.
 */
public sealed interface MaterialPass permits StandardPass {
    /**
     * @return the stage the pass is drawn in
     */
    @NotNull DrawStage getStage();

    /**
     * @return how the pass combines with what is drawn below
     */
    @NotNull BlendMode getBlendMode();
}
