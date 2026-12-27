package org.fogofwarlabs.sc4j.engine.client.render.sprite;

import org.fogofwarlabs.sc4j.engine.client.render.CanvasPoolScenario;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentResource;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the sources of the same palette are equal, so that a pool tracks a palette once, and that its texture holds every index.
 */
final class PaletteTextureTest {
    private static final int PALETTE_SIZE = 256;
    private static final int RED = 0xFFFF0000;

    @Test
    void sources_of_the_same_palette_should_share_one_pool_entry() {
        Palette palette = new Palette(new int[]{RED});
        Palette other = new Palette(new int[]{RED});

        Assertions.assertEquals(PaletteTexture.source(palette), PaletteTexture.source(palette));
        Assertions.assertNotEquals(PaletteTexture.source(palette), PaletteTexture.source(other), "another palette instance");

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1))) {
            ResidentResource<PaletteTexture> entry = residency.getPool().track(PaletteTexture.source(palette));
            PaletteTexture texture = entry.acquire();

            Assertions.assertSame(entry, residency.getPool().track(PaletteTexture.source(palette)));
            Assertions.assertNotNull(texture);
            Assertions.assertSame(palette, texture.getPalette());
            Assertions.assertEquals(PALETTE_SIZE, texture.getTexture().getWidth());
            Assertions.assertEquals(1, texture.getTexture().getHeight());
        }
    }
}
