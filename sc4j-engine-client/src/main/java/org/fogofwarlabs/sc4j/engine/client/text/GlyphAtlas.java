package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.TextureAtlas;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Holds the engine default glyph atlas of distance field text on a {@link GraphicsDevice}, drawn with {@link Canvas#drawDistanceField}.
 * <p>
 * Pages are {@value #PAGE_SIZE} by {@value #PAGE_SIZE} one-byte {@link TexelFormat#R8} textures of a {@link TextureAtlas}, sampled linearly,
 * whose places keep {@value #MARGIN} texels free to their right and below them. The texels of each page are kept in memory and the changed
 * rectangle of each page is uploaded by {@link #upload()}.
 */
public final class GlyphAtlas implements AutoCloseable {
    /**
     * The page width and height in texels.
     */
    public static final int PAGE_SIZE = 0x400;
    /**
     * The texels a glyph keeps free to its right and below it.
     */
    private static final int MARGIN = 2;

    /**
     * Holds a placed glyph: its page texture and texel rectangle.
     */
    public static final class Slot {
        private final @NotNull Texture page;

        private final int x;
        private final int y;
        private final int width;
        private final int height;

        private Slot(@NotNull Texture page, int x, int y, int width, int height) {
            this.page = page;

            this.x      = x;
            this.y      = y;
            this.width  = width;
            this.height = height;
        }

        /**
         * @return the page texture
         */
        public @NotNull Texture getPage() {
            return this.page;
        }

        /**
         * @return the left texel
         */
        public int getX() {
            return this.x;
        }

        /**
         * @return the top texel
         */
        public int getY() {
            return this.y;
        }

        /**
         * @return the width in texels
         */
        public int getWidth() {
            return this.width;
        }

        /**
         * @return the height in texels
         */
        public int getHeight() {
            return this.height;
        }
    }

    /**
     * Holds the texels of one page and its dirty rectangle.
     */
    private static final class Page {
        private final byte @NotNull [] texels;

        private int dirtyLeft;
        private int dirtyTop;
        private int dirtyRight;
        private int dirtyBottom;

        private Page() {
            this.texels = new byte[PAGE_SIZE * PAGE_SIZE];

            this.dirtyLeft   = 0;
            this.dirtyTop    = 0;
            this.dirtyRight  = PAGE_SIZE;
            this.dirtyBottom = PAGE_SIZE;
        }
    }

    private final @NotNull TextureAtlas atlas;

    private final @NotNull Map<@NotNull Texture, @NotNull Page> pages;

    /**
     * The staging memory of {@link #upload()}, grown on demand.
     */
    private @Nullable ByteBuffer uploadTexels;

    /**
     * Creates a {@link GlyphAtlas} instance.
     *
     * @param device the device that owns the page textures
     */
    public GlyphAtlas(@NotNull GraphicsDevice device) {
        this.atlas = new TextureAtlas(device, TextureSpec.of(PAGE_SIZE, PAGE_SIZE, TexelFormat.R8), TextureSampling.LINEAR, MARGIN);

        this.pages = new LinkedHashMap<>();

        this.uploadTexels = null;
    }

    /**
     * Places a glyph's distance field. A new page is uploaded whole.
     *
     * @param texels the row-major texels, {@code width * height} bytes
     * @param width  the width in texels
     * @param height the height in texels
     * @return the slot, or {@code null} if the glyph with its margin is larger than a page
     */
    public @Nullable Slot add(byte @NotNull [] texels, int width, int height) {
        TextureAtlas.Place place = this.atlas.allocate(width, height);

        if (place == null) {
            return null;
        }

        Page page = this.pages.computeIfAbsent(place.getPage(), texture -> new Page());
        int left = place.getX();
        int top = place.getY();

        for (int row = 0; row < height; row++) {
            System.arraycopy(texels, row * width, page.texels, (top + row) * PAGE_SIZE + left, width);
        }

        page.dirtyLeft   = Math.min(page.dirtyLeft, left);
        page.dirtyTop    = Math.min(page.dirtyTop, top);
        page.dirtyRight  = Math.max(page.dirtyRight, left + width);
        page.dirtyBottom = Math.max(page.dirtyBottom, top + height);

        return new Slot(place.getPage(), left, top, width, height);
    }


    /**
     * Uploads the changed texels of every page.
     */
    public void upload() {
        for (Map.Entry<Texture, Page> entry : this.pages.entrySet()) {
            Page page = entry.getValue();

            if (page.dirtyRight <= page.dirtyLeft || page.dirtyBottom <= page.dirtyTop) {
                continue;
            }

            int width = page.dirtyRight - page.dirtyLeft;
            int height = page.dirtyBottom - page.dirtyTop;
            ByteBuffer buffer = this.uploadTexels;

            if (buffer == null || buffer.capacity() < width * height) {
                buffer            = ByteBuffer.allocateDirect(width * height);
                this.uploadTexels = buffer;
            }

            buffer.clear();

            for (int row = 0; row < height; row++) {
                buffer.put(page.texels, (page.dirtyTop + row) * PAGE_SIZE + page.dirtyLeft, width);
            }

            buffer.flip();
            entry.getKey().write(page.dirtyLeft, page.dirtyTop, width, height, buffer);

            page.dirtyLeft   = PAGE_SIZE;
            page.dirtyTop    = PAGE_SIZE;
            page.dirtyRight  = 0;
            page.dirtyBottom = 0;
        }
    }


    /**
     * Disposes resources.
     * <p>
     * Releases the page textures.
     */
    @Override
    public void close() {
        this.atlas.close();
        this.pages.clear();
    }
}
