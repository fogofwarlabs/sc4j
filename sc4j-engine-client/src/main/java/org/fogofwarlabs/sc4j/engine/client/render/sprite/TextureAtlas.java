package org.fogofwarlabs.sc4j.engine.client.render.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Places rectangles on page textures of one spec that the atlas creates on a {@link GraphicsDevice} as they fill: a client side dynamic atlas
 * whose places the caller writes ({@link Texture#writeLevel}) and draws by their texel rectangle.
 * <p>
 * A place takes its size plus the spacing on its page: the spacing stays free to its right and below it. Pages are filled by shelves. A
 * rectangle goes into the most recently released place of exactly its size; without one, into the first page and the first shelf that is at
 * least its height plus the spacing high with its width plus the spacing free at the shelf's cursor, which then moves by that width. Without
 * such a shelf a new one of its height plus the spacing opens below the last if it fits the page; without such a page a new page is created.
 */
public final class TextureAtlas implements AutoCloseable {
    /**
     * Holds a placed rectangle: its page texture and texel rectangle.
     */
    public static final class Place {
        private final @NotNull TextureAtlas atlas;
        private final @NotNull Texture page;

        private final int x;
        private final int y;
        private final int width;
        private final int height;

        private boolean released;

        private Place(@NotNull TextureAtlas atlas, @NotNull Texture page, int x, int y, int width, int height) {
            this.atlas = atlas;
            this.page  = page;

            this.x      = x;
            this.y      = y;
            this.width  = width;
            this.height = height;

            this.released = false;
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

        /**
         * @return {@code true} if the place was released ({@link TextureAtlas#release}), {@code false} otherwise
         */
        public boolean isReleased() {
            return this.released;
        }
    }

    /**
     * Holds one shelf of a page: its top, height and cursor.
     */
    private static final class Shelf {
        private final int top;
        private final int height;

        private int cursor;

        private Shelf(int top, int height) {
            this.top    = top;
            this.height = height;

            this.cursor = 0;
        }
    }

    /**
     * Holds one page: its texture, its shelves and the top of the next shelf.
     */
    private static final class Page {
        private final @NotNull Texture texture;

        private final @NotNull List<@NotNull Shelf> shelves;
        private int nextTop;

        private Page(@NotNull Texture texture) {
            this.texture = texture;

            this.shelves = new ArrayList<>();
            this.nextTop = 0;
        }
    }

    private static long getSizeKey(int width, int height) {
        return (long) width << Integer.SIZE | height;
    }


    private final @NotNull GraphicsDevice device;
    private final @NotNull TextureLayout pageLayout;
    private final @NotNull TextureSampling sampling;
    private final int spacing;

    private final @NotNull List<@NotNull Page> pages;
    private final @NotNull List<@NotNull Texture> pageTextures;
    private final @NotNull Map<@NotNull Long, @NotNull Deque<@NotNull Place>> releasedPlaces;

    private boolean closed;

    /**
     * Creates a {@link TextureAtlas} instance without pages.
     *
     * @param device   the device that creates the page textures
     * @param pageSpec the spec of a page, of one layer
     * @param sampling the sampling of the pages
     * @param spacing  the texels a place keeps free to its right and below it, or {@code 0}
     * @throws IllegalArgumentException if the spec has more layers than one or the device takes no texture of it, or the spacing is negative
     */
    public TextureAtlas(@NotNull GraphicsDevice device, @NotNull TextureSpec pageSpec, @NotNull TextureSampling sampling, int spacing) {
        if (pageSpec.getLayerCount() != 1) {
            throw Exceptions.newIllegalArgumentException("An atlas page has one layer, not {0}.", pageSpec.getLayerCount());
        }

        if (spacing < 0) {
            throw Exceptions.newIllegalArgumentException("The spacing {0} is negative.", spacing);
        }

        this.device     = device;
        this.pageLayout = device.createLayout(pageSpec);
        this.sampling   = sampling;
        this.spacing    = spacing;

        this.pages          = new ArrayList<>();
        this.pageTextures   = new ArrayList<>();
        this.releasedPlaces = new HashMap<>();

        this.closed = false;
    }

    /**
     * @return the spec of a page
     */
    public @NotNull TextureSpec getPageSpec() {
        return this.pageLayout.getSpec();
    }

    /**
     * @return the sampling of the pages
     */
    public @NotNull TextureSampling getSampling() {
        return this.sampling;
    }

    /**
     * @return the texels a place keeps free to its right and below it
     */
    public int getSpacing() {
        return this.spacing;
    }

    /**
     * @return the page textures in the order they were created, unmodifiable
     */
    public @NotNull List<@NotNull Texture> getPages() {
        return Collections.unmodifiableList(this.pageTextures);
    }


    /**
     * Places a rectangle, creating a page when no page takes it.
     *
     * @param width  the width in texels
     * @param height the height in texels
     * @return the place, or {@code null} if the rectangle with the spacing is larger than a page
     * @throws IllegalArgumentException if a dimension is negative
     * @throws IllegalStateException    if the atlas is closed
     */
    public @Nullable Place allocate(int width, int height) {
        this.requireOpen();

        if (width < 0 || height < 0) {
            throw Exceptions.newIllegalArgumentException("A place of {0} by {1} has a negative size.", width, height);
        }

        TextureSpec spec = this.pageLayout.getSpec();

        if (width + this.spacing > spec.getWidth() || height + this.spacing > spec.getHeight()) {
            return null;
        }

        Deque<Place> released = this.releasedPlaces.get(getSizeKey(width, height));

        if (released != null && !released.isEmpty()) {
            Place place = released.pop();

            return new Place(this, place.page, place.x, place.y, width, height);
        }

        for (Page page : this.pages) {
            Place place = this.place(page, width, height);

            if (place != null) {
                return place;
            }
        }

        Page page = new Page(this.device.createTexture(this.pageLayout, this.sampling));

        this.pages.add(page);
        this.pageTextures.add(page.texture);

        return this.place(page, width, height);
    }

    /**
     * Places a rectangle on the first shelf of a page that takes it, or on a shelf opened below the last.
     *
     * @param page   the page
     * @param width  the width in texels
     * @param height the height in texels
     * @return the place, or {@code null} if no shelf takes the rectangle and a new one does not fit the page
     */
    private @Nullable Place place(@NotNull Page page, int width, int height) {
        TextureSpec spec = this.pageLayout.getSpec();
        int takenWidth = width + this.spacing;
        int takenHeight = height + this.spacing;
        Shelf found = null;

        for (Shelf shelf : page.shelves) {
            if (takenHeight <= shelf.height && takenWidth <= spec.getWidth() - shelf.cursor) {
                found = shelf;

                break;
            }
        }

        if (found == null) {
            if (page.nextTop + takenHeight > spec.getHeight()) {
                return null;
            }

            found = new Shelf(page.nextTop, takenHeight);

            page.nextTop += takenHeight;
            page.shelves.add(found);
        }

        Place place = new Place(this, page.texture, found.cursor, found.top, width, height);

        found.cursor += takenWidth;

        return place;
    }

    /**
     * Releases a place: a later rectangle of exactly its size takes it again ({@link #allocate}). Its texels stay until they are written again.
     *
     * @param place the place, of this atlas
     * @throws IllegalArgumentException if the place belongs to another atlas
     * @throws IllegalStateException    if the place was released already or the atlas is closed
     */
    public void release(@NotNull Place place) {
        this.requireOpen();

        if (place.atlas != this) {
            throw Exceptions.newIllegalArgumentException("The place belongs to another atlas.");
        }

        if (place.released) {
            throw Exceptions.newIllegalStateException("The place was released already.");
        }

        place.released = true;
        this.releasedPlaces.computeIfAbsent(getSizeKey(place.width, place.height), key -> new ArrayDeque<>()).push(place);
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The atlas is closed.");
        }
    }


    /**
     * Disposes resources: closes the page textures. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        for (Page page : this.pages) {
            IgnoreException.execute(
                    page.texture::close
            );
        }

        this.pages.clear();
        this.pageTextures.clear();
        this.releasedPlaces.clear();
    }
}
