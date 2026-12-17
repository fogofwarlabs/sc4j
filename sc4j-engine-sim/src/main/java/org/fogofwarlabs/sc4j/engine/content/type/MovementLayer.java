package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Identifies one movement layer, such as the ground or the air. Every unit type moves on one layer ({@code UnitProperties.MOVEMENT_LAYER});
 * the layer properties ({@code MovementLayerProperties}) set whether its units path around obstacles and collide. Every content registers the
 * engine layers first, in the order of {@link #getEngineLayers()}, and the layers of a mod after them.
 */
public final class MovementLayer extends ContentType {
    /**
     * The kind of the movement layers.
     */
    public static final @NotNull ContentKind<MovementLayer> KIND = new ContentKind<>("movementLayers", MovementLayer::new);

    /**
     * The ground: units path around terrain and structures and collide with each other. The layer of a unit type that names none.
     */
    public static final @NotNull MovementLayer GROUND = new MovementLayer(ContentId.of(ContentId.ENGINE_NAMESPACE, "ground"));
    /**
     * The air: units move straight to their destination and do not collide.
     */
    public static final @NotNull MovementLayer AIR = new MovementLayer(ContentId.of(ContentId.ENGINE_NAMESPACE, "air"));

    private static final @NotNull List<@NotNull MovementLayer> ENGINE_LAYERS = List.of(GROUND, AIR);

    /**
     * @return the engine layers in the order every content registers them, so they have the same index in every content
     */
    public static @NotNull List<@NotNull MovementLayer> getEngineLayers() {
        return ENGINE_LAYERS;
    }

    /**
     * Creates a {@link MovementLayer} instance, for a layer of a mod.
     *
     * @param id the content id
     */
    public MovementLayer(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the movement layers, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<MovementLayer> getKind() {
        return KIND;
    }
}
