package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.jetbrains.annotations.NotNull;

/**
 * Names a stage of sprite drawing. A sprite drawer draws the passes of every sprite of one stage before the next stage, so that the shadows
 * ({@link #SHADOW}) lie under every body ({@link #BODY}). A game may name stages of its own; stages are compared by identity.
 */
public final class DrawStage {
    /**
     * The stage of shadows on the ground, drawn under the bodies.
     */
    public static final @NotNull DrawStage SHADOW = new DrawStage("shadow");
    /**
     * The stage of the sprites themselves.
     */
    public static final @NotNull DrawStage BODY = new DrawStage("body");

    private final @NotNull String name;

    /**
     * Creates a {@link DrawStage} instance.
     *
     * @param name the name of the stage, for diagnostics
     */
    public DrawStage(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the name of the stage, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the name of the stage
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
