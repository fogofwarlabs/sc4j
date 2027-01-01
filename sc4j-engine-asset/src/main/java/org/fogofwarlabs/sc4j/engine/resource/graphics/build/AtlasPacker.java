package org.fogofwarlabs.sc4j.engine.resource.graphics.build;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Packs rectangles into one atlas, row by row (shelves) from the tallest rectangle down. Every place starts at a multiple of the alignment,
 * and at least the padding stays free between two rectangles and between a rectangle and the atlas edge. Requests with equal content keys
 * share one place; empty rectangles take place {@code 0, 0} and no room. The result depends only on the requests and their order.
 * <p>
 * The packer aims at a square atlas: the shelf width is the side of the square of the packed area, at least the widest rectangle and at most
 * the maximum width.
 */
public final class AtlasPacker {
    /**
     * Holds one place to pack: the first request of a content key, or a request without key.
     */
    private static final class Item {
        private final int request;
        private final int width;
        private final int height;

        private int x;
        private int y;

        private Item(int request, int width, int height) {
            this.request = request;
            this.width   = width;
            this.height  = height;

            this.x = 0;
            this.y = 0;
        }
    }

    private static final @NotNull Comparator<Item> PACKING_ORDER = Comparator.<Item>comparingInt(item -> -item.height)
                                                                             .thenComparingInt(item -> -item.width)
                                                                             .thenComparingInt(item -> item.request);


    private final int maximumWidth;
    private final int maximumHeight;
    private final int alignment;
    private final int padding;

    /**
     * Creates an {@link AtlasPacker} instance.
     *
     * @param maximumWidth  the largest atlas width, at least {@code 1}
     * @param maximumHeight the largest atlas height, at least {@code 1}
     * @param alignment     the multiple every place and the atlas size start at, at least {@code 1}, for example {@code 4} for blocks
     * @param padding       the free units around every rectangle, at least {@code 0}
     * @throws IllegalArgumentException if a value is out of its range
     */
    public AtlasPacker(int maximumWidth, int maximumHeight, int alignment, int padding) {
        if (maximumWidth < 1 || maximumHeight < 1 || alignment < 1 || padding < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid atlas packer: {0}x{1}, alignment {2}, padding {3}",
                                                         maximumWidth, maximumHeight, alignment, padding);
        }

        this.maximumWidth  = maximumWidth;
        this.maximumHeight = maximumHeight;
        this.alignment     = alignment;
        this.padding       = padding;
    }

    /**
     * @return the largest atlas width
     */
    public int getMaximumWidth() {
        return this.maximumWidth;
    }

    /**
     * @return the largest atlas height
     */
    public int getMaximumHeight() {
        return this.maximumHeight;
    }

    /**
     * @return the multiple every place and the atlas size start at
     */
    public int getAlignment() {
        return this.alignment;
    }

    /**
     * @return the free units around every rectangle
     */
    public int getPadding() {
        return this.padding;
    }


    /**
     * Packs rectangles into one atlas.
     *
     * @param requests the rectangles
     * @return the plan: the atlas size and the place of each request in request order
     * @throws IllegalArgumentException if requests of one content key have different sizes, or the rectangles do not fit the maximum size
     */
    public @NotNull AtlasPlan pack(@NotNull List<@NotNull AtlasRequest> requests) {
        int[] xs = new int[requests.size()];
        int[] ys = new int[requests.size()];
        int[] owners = new int[requests.size()];
        List<Item> items = new ArrayList<>(requests.size());
        Map<Object, Integer> firstRequests = new HashMap<>();
        Item[] itemsByRequest = new Item[requests.size()];
        long area = 0;
        int widest = 0;

        for (int index = 0; index < requests.size(); index++) {
            AtlasRequest request = requests.get(index);
            Object key = request.findContentKey();
            Integer first = key != null ? firstRequests.putIfAbsent(key, index) : null;

            if (first != null) {
                AtlasRequest shared = requests.get(first);

                if (shared.getWidth() != request.getWidth() || shared.getHeight() != request.getHeight()) {
                    throw Exceptions.newIllegalArgumentException("The requests {0} and {1} share a content key but not their size.", first, index);
                }

                owners[index] = first;

                continue;
            }

            owners[index] = index;

            if (request.getWidth() == 0 || request.getHeight() == 0) {
                continue;
            }

            Item item = new Item(index, request.getWidth(), request.getHeight());
            long cellWidth = this.alignUp((long) item.width + this.padding);
            long cellHeight = this.alignUp((long) item.height + this.padding);

            items.add(item);
            itemsByRequest[index] = item;

            area += cellWidth * cellHeight;
            widest = (int) Math.max(widest, cellWidth);
        }

        items.sort(PACKING_ORDER);

        long start = this.alignUp(this.padding);
        long side = start + (long) Math.ceil(Math.sqrt((double) area));
        long shelfWidth = Math.min(this.maximumWidth, this.alignUp(Math.max(side, start + widest)));
        long x = start;
        long y = start;
        long shelfHeight = 0;
        long right = 1;
        long bottom = 1;

        for (Item item : items) {
            if (x > start && x + item.width + this.padding > shelfWidth) {
                x           = start;
                y           = this.alignUp(y + shelfHeight + this.padding);
                shelfHeight = 0;
            }

            if (x + item.width + this.padding > this.maximumWidth) {
                throw Exceptions.newIllegalArgumentException("The {0}x{1} rectangle {2} is wider than the {3} atlas width.",
                                                             item.width, item.height, item.request, this.maximumWidth);
            }

            item.x      = (int) x;
            item.y      = (int) y;
            shelfHeight = Math.max(shelfHeight, item.height);
            right       = Math.max(right, x + item.width + this.padding);
            bottom      = Math.max(bottom, y + item.height + this.padding);
            x           = this.alignUp(x + item.width + this.padding);
        }

        long width = this.alignUp(right);
        long height = this.alignUp(bottom);

        if (width > this.maximumWidth || height > this.maximumHeight) {
            throw Exceptions.newIllegalArgumentException("The rectangles need a {0}x{1} atlas; the largest is {2}x{3}.",
                                                         width, height, this.maximumWidth, this.maximumHeight);
        }

        for (int index = 0; index < requests.size(); index++) {
            Item item = itemsByRequest[owners[index]];

            if (item != null) {
                xs[index] = item.x;
                ys[index] = item.y;
            }
        }

        return new AtlasPlan((int) width, (int) height, xs, ys);
    }

    private long alignUp(long value) {
        return (value + this.alignment - 1) / this.alignment * this.alignment;
    }
}
