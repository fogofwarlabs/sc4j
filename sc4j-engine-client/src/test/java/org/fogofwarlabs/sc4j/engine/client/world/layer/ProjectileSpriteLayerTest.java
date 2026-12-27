package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.render.CanvasPoolScenario;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSelector;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprites;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.StandardPresentationEventBus;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileEndedEvent;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileLaunchedEvent;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceType;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that {@link ProjectileSpriteLayer} hears the projectile events of its presentation bus from its creation until it is closed.
 */
final class ProjectileSpriteLayerTest {
    /**
     * A provider without resources, for sprites of no visual type.
     */
    private static final @NotNull ResourceProvider NO_RESOURCES = new ResourceProvider() {
        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
            throw ResourceNotFoundException.create(type, key);
        }
    };

    @Test
    void the_layer_hears_the_projectile_events_until_it_is_closed() throws IOException {
        ShapeWorldScenario world = new ShapeWorldScenario();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        EventBus events = world.getGame().getEvents();

        bus.attach(new Simulation(world.getGame()));

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
             VisualSprites sprites = VisualSprites.open(NO_RESOURCES, world.getGame().getContentDefinition(), residency.getPool(),
                                                        MaterialSelector.STANDARD)) {
            ProjectileSpriteLayer layer = new ProjectileSpriteLayer(world.getCanvas(), world.getView(), bus, sprites, visual -> null);

            Assertions.assertTrue(events.getChannel(ProjectileLaunchedEvent.TYPE).isListened(), "launches add the flights");
            Assertions.assertTrue(events.getChannel(ProjectileEndedEvent.TYPE).isListened(), "ends start the impacts");
            Assertions.assertEquals(0, layer.getImpactCount());

            layer.close();
        }

        Assertions.assertFalse(events.getChannel(ProjectileLaunchedEvent.TYPE).isListened());
        Assertions.assertFalse(events.getChannel(ProjectileEndedEvent.TYPE).isListened());
    }
}
