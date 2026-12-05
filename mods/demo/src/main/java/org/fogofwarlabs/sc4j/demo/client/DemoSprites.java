package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.engine.client.display.DetailUtils;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.ImpactSprite;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprites;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Binds the demo's visuals to their pictures: the engine {@link VisualSprites} of the content (the sheet of every visual in the pack, with its
 * detail sheets; the simulation plays the frames) and the impacts of the projectile visuals of the demo art, presentation effects of the
 * client: the arrow ends in a spark, the hurled stone in dust, each frame shown {@value #IMPACT_STEP_TICKS} ticks.
 */
public final class DemoSprites {
    /**
     * The ticks each frame of an impact shows.
     */
    public static final int IMPACT_STEP_TICKS = 3;

    /**
     * The impacts of the demo art: the projectile visual's id and the sheet of its impact.
     */
    private static final @NotNull List<@NotNull ProjectileImpact> IMPACTS = List.of(new ProjectileImpact("arrow", "spark"),
                                                                                    new ProjectileImpact("hurled-stone", "dust"));

    /**
     * Names the impact sheet of one projectile visual of the demo art.
     */
    private static final class ProjectileImpact {
        private final @NotNull String visualId;
        private final @NotNull String impactId;

        private ProjectileImpact(@NotNull String visualId, @NotNull String impactId) {
            this.visualId = visualId;
            this.impactId = impactId;
        }
    }

    /**
     * Loads the sprites of every visual type of the content that has a sheet in the pack, and the impacts of the projectiles of the demo art.
     *
     * @param content    the demo content with its pack
     * @param definition the content definition of the demo's games, with the visual types
     * @return the created {@link DemoSprites} instance
     * @throws IOException if a sheet cannot be read
     */
    public static @NotNull DemoSprites load(@NotNull DemoContent content, @NotNull ContentDefinition definition) throws IOException {
        VisualSprites visuals = VisualSprites.load(content.getPack(), definition);
        Map<VisualType, ImpactSprite> impacts = new IdentityHashMap<>();

        for (VisualType type : definition.getTypes(VisualType.KIND).getTypes()) {
            for (ProjectileImpact art : IMPACTS) {
                if (art.visualId.equals(type.getId().getName())) {
                    impacts.put(type, new ImpactSprite(DetailUtils.loadSpriteSheets(content.getPack(), ResourceKey.of(art.impactId)),
                                                       IMPACT_STEP_TICKS));
                }
            }
        }

        return new DemoSprites(visuals, impacts);
    }

    private final @NotNull VisualSprites visuals;
    private final @NotNull Map<@NotNull VisualType, @NotNull ImpactSprite> impacts;

    private DemoSprites(@NotNull VisualSprites visuals, @NotNull Map<@NotNull VisualType, @NotNull ImpactSprite> impacts) {
        this.visuals = visuals;
        this.impacts = impacts;
    }

    /**
     * @return the sprites of the visual types
     */
    public @NotNull VisualSprites getVisuals() {
        return this.visuals;
    }

    /**
     * Finds the impact of a projectile visual.
     *
     * @param type the visual type of the projectile
     * @return the impact, or {@code null} for a visual without one
     */
    public @Nullable ImpactSprite findImpact(@NotNull VisualType type) {
        return this.impacts.get(type);
    }
}
