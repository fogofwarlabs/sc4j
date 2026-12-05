package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Identifies one named animation of the animation sets, such as idle, walk or death. An animation library registers its kinds and owns
 * their indices; a mod declares its kinds once, as constants, or takes them from the library it loaded.
 * <p>
 * The engine kinds ({@link #getEngineKinds()}) are the animations the engine default animation system plays by what a unit does; every
 * animation library holds them first, so a set names their animations without declaring them.
 */
public final class AnimationKind extends ContentType {
    /**
     * The kind of the animation kinds of the animation library.
     */
    public static final @NotNull ContentKind<AnimationKind> KIND = new ContentKind<>("animationKinds");

    /**
     * The animation of an entity that stands, and the one an entity plays when its set has none of the kind it should play.
     */
    public static final @NotNull AnimationKind IDLE = new AnimationKind(ContentId.of(ContentId.ENGINE_NAMESPACE, "idle"));
    /**
     * The animation of a unit that moves.
     */
    public static final @NotNull AnimationKind WALK = new AnimationKind(ContentId.of(ContentId.ENGINE_NAMESPACE, "walk"));
    /**
     * The animation of a unit that attacks a target in its range.
     */
    public static final @NotNull AnimationKind ATTACK = new AnimationKind(ContentId.of(ContentId.ENGINE_NAMESPACE, "attack"));
    /**
     * The animation of a building under construction.
     */
    public static final @NotNull AnimationKind CONSTRUCT = new AnimationKind(ContentId.of(ContentId.ENGINE_NAMESPACE, "construct"));
    /**
     * The animation of a unit that died and stays dying for a while.
     */
    public static final @NotNull AnimationKind DEATH = new AnimationKind(ContentId.of(ContentId.ENGINE_NAMESPACE, "death"));

    private static final @NotNull List<@NotNull AnimationKind> ENGINE_KINDS = List.of(IDLE, WALK, ATTACK, CONSTRUCT, DEATH);

    /**
     * @return the engine kinds in the order every animation library registers them, so they have the same index in every library
     */
    public static @NotNull List<@NotNull AnimationKind> getEngineKinds() {
        return ENGINE_KINDS;
    }

    /**
     * Creates an {@link AnimationKind} instance.
     *
     * @param id the content id
     */
    public AnimationKind(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the animation kinds of the animation library, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<AnimationKind> getKind() {
        return KIND;
    }
}
