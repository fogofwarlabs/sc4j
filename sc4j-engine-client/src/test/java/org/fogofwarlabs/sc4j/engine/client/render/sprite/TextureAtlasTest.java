package org.fogofwarlabs.sc4j.engine.client.render.sprite;

import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSpec;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link TextureAtlas} fills shelves with the spacing, opens shelves and pages as they fill, refuses a rectangle larger than a page and
 * places a rectangle in a released place of its size.
 */
final class TextureAtlasTest {
    private static final int PAGE_SIZE = 16;
    private static final int SPACING = 1;
    private static final int TALL = 6;
    private static final int SHORT = 3;

    private static @NotNull TextureAtlas createAtlas(@NotNull ImageGraphicsDevice device) {
        return new TextureAtlas(device, TextureSpec.of(PAGE_SIZE, PAGE_SIZE, TexelFormat.R8), TextureSampling.NEAREST, SPACING);
    }

    private static @NotNull TextureAtlas.Place allocate(@NotNull TextureAtlas atlas, int width, int height) {
        TextureAtlas.Place place = atlas.allocate(width, height);

        Assertions.assertNotNull(place, "a rectangle that fits a page");

        return place;
    }

    @Test
    void allocate_should_fill_shelves_with_the_spacing_and_open_shelves_and_pages_as_they_fill() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(1, 1);

        try (TextureAtlas atlas = createAtlas(device)) {
            TextureAtlas.Place first = allocate(atlas, TALL, TALL);
            TextureAtlas.Place second = allocate(atlas, SHORT, SHORT);
            TextureAtlas.Place taller = allocate(atlas, SHORT, TALL + 1);
            TextureAtlas.Place wide = allocate(atlas, PAGE_SIZE - SPACING, PAGE_SIZE - SPACING);

            Assertions.assertEquals(0, first.getX());
            Assertions.assertEquals(0, first.getY());
            Assertions.assertEquals(TALL + SPACING, second.getX(), "the next place on the shelf after the spacing");
            Assertions.assertEquals(0, second.getY());
            Assertions.assertEquals(0, taller.getX());
            Assertions.assertEquals(TALL + SPACING, taller.getY(), "a new shelf below the first");
            Assertions.assertSame(first.getPage(), taller.getPage());
            Assertions.assertNotSame(first.getPage(), wide.getPage(), "a new page");
            Assertions.assertEquals(2, atlas.getPages().size());
            Assertions.assertEquals(TexelFormat.R8, first.getPage().getFormat());
            Assertions.assertNull(atlas.allocate(PAGE_SIZE, 1), "larger than a page with the spacing");
        }

        Assertions.assertEquals(0, device.getMemory().getTextureBytes(), "closing closes the pages");
    }

    @Test
    void allocate_should_take_the_released_place_of_the_same_size_again() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(1, 1);

        try (TextureAtlas atlas = createAtlas(device)) {
            TextureAtlas.Place released = allocate(atlas, SHORT, SHORT);

            allocate(atlas, TALL, TALL);
            atlas.release(released);

            TextureAtlas.Place other = allocate(atlas, SHORT, TALL);
            TextureAtlas.Place again = allocate(atlas, SHORT, SHORT);

            Assertions.assertTrue(released.isReleased());
            Assertions.assertNotEquals(released.getX(), other.getX(), "another size takes no released place");
            Assertions.assertEquals(released.getX(), again.getX());
            Assertions.assertEquals(released.getY(), again.getY());
            Assertions.assertSame(released.getPage(), again.getPage());
            Assertions.assertThrows(IllegalStateException.class, () -> atlas.release(released));
        }
    }
}
