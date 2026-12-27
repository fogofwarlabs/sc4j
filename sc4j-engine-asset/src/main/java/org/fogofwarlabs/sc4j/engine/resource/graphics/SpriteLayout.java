package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Holds the geometry of a sprite sheet, which stays when its pixels are not loaded: a frame box with an anchor, an atlas and the frames in
 * it ({@link SpriteFrame}), and per-frame values ({@link FrameProperty}). Every position and size is in layout units, an integer grid the
 * content chooses; {@link #getUnitsPerPixel} units make one projected pixel at zoom {@code 1}.
 * <p>
 * The box is the reference of the anchor, of mirroring and of culling: the anchor is the point of the box placed on an object's position, a
 * mirrored frame starts at {@code boxWidth - x - width} with the anchor at {@code boxWidth - anchorX}, and a frame is culled by its own
 * rectangle, which may leave the box. Every frame lies inside the atlas; every layer of the sheet samples the same atlas rectangle, scaled to
 * its own resolution. How a frame number of an animation maps to a frame (directions, mirroring) is decided by the content that draws it.
 */
public final class SpriteLayout {
    /**
     * Builds {@link SpriteLayout} instances.
     */
    public static final class Builder {
        private final int boxWidth;
        private final int boxHeight;

        private int anchorX;
        private int anchorY;
        private int unitsPerPixel;

        private final int atlasWidth;
        private final int atlasHeight;

        private final @NotNull List<@NotNull SpriteFrame> frames;
        private final @NotNull Map<@NotNull FrameProperty<?>, @NotNull Map<@NotNull Integer, @NotNull Object>> values;

        private Builder(int boxWidth, int boxHeight, int atlasWidth, int atlasHeight) {
            this.boxWidth  = boxWidth;
            this.boxHeight = boxHeight;

            this.anchorX       = 0;
            this.anchorY       = 0;
            this.unitsPerPixel = 1;

            this.atlasWidth  = atlasWidth;
            this.atlasHeight = atlasHeight;

            this.frames = new ArrayList<>();
            this.values = new IdentityHashMap<>();
        }

        /**
         * Sets the anchor, by default the top-left corner of the box.
         *
         * @param anchorX the horizontal position of the anchor relative to the box, in layout units
         * @param anchorY the vertical position of the anchor relative to the box, in layout units
         * @return this instance for chaining
         */
        public @NotNull Builder setAnchor(int anchorX, int anchorY) {
            this.anchorX = anchorX;
            this.anchorY = anchorY;

            return this;
        }

        /**
         * Sets how many layout units make one projected pixel at zoom {@code 1}, by default {@code 1}.
         *
         * @param unitsPerPixel the layout units per pixel, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is below {@code 1}
         */
        public @NotNull Builder setUnitsPerPixel(int unitsPerPixel) {
            if (unitsPerPixel < 1) {
                throw Exceptions.newIllegalArgumentException("A layout has at least one unit per pixel, not {0}.", unitsPerPixel);
            }

            this.unitsPerPixel = unitsPerPixel;

            return this;
        }

        /**
         * Adds a frame after the frames added before.
         *
         * @param frame the frame
         * @return this instance for chaining
         */
        public @NotNull Builder addFrame(@NotNull SpriteFrame frame) {
            this.frames.add(frame);

            return this;
        }

        /**
         * Sets the value of a property for one frame; the frames without a value of the property take its default.
         *
         * @param <T>      the type of the value
         * @param property the property
         * @param frame    the frame index, a frame added before {@link #build()}
         * @param value    the value
         * @return this instance for chaining
         * @throws IllegalArgumentException if the frame index is negative
         */
        public <T> @NotNull Builder setValue(@NotNull FrameProperty<T> property, int frame, @NotNull T value) {
            if (frame < 0) {
                throw Exceptions.newIllegalArgumentException("No frame {0}.", frame);
            }

            this.values.computeIfAbsent(property, ignored -> new HashMap<>()).put(frame, property.getType().cast(value));

            return this;
        }


        /**
         * Builds a {@link SpriteLayout} instance of the frames and values set so far.
         *
         * @return the built {@link SpriteLayout} instance
         * @throws IllegalArgumentException if the box is negative, the atlas is empty, a frame leaves the atlas or a value names no frame
         */
        public @NotNull SpriteLayout build() {
            return new SpriteLayout(this);
        }
    }

    /**
     * Creates a {@link Builder} instance.
     *
     * @param boxWidth    the width of the frame box in layout units, at least {@code 0}
     * @param boxHeight   the height of the frame box in layout units, at least {@code 0}
     * @param atlasWidth  the width of the atlas in layout units, at least {@code 1}
     * @param atlasHeight the height of the atlas in layout units, at least {@code 1}
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder(int boxWidth, int boxHeight, int atlasWidth, int atlasHeight) {
        return new Builder(boxWidth, boxHeight, atlasWidth, atlasHeight);
    }


    private final int boxWidth;
    private final int boxHeight;

    private final int anchorX;
    private final int anchorY;
    private final int unitsPerPixel;

    private final int atlasWidth;
    private final int atlasHeight;

    private final @NotNull List<@NotNull SpriteFrame> frames;
    private final @NotNull Map<@NotNull FrameProperty<?>, @NotNull FrameValues<?>> values;

    private SpriteLayout(@NotNull Builder builder) {
        if (builder.boxWidth < 0 || builder.boxHeight < 0) {
            throw Exceptions.newIllegalArgumentException("The frame box must not be negative: {0}x{1}", builder.boxWidth, builder.boxHeight);
        }

        if (builder.atlasWidth < 1 || builder.atlasHeight < 1) {
            throw Exceptions.newIllegalArgumentException("The atlas must not be empty: {0}x{1}", builder.atlasWidth, builder.atlasHeight);
        }

        for (int index = 0; index < builder.frames.size(); index++) {
            SpriteFrame frame = builder.frames.get(index);

            if ((long) frame.getAtlasX() + frame.getWidth() > builder.atlasWidth ||
                (long) frame.getAtlasY() + frame.getHeight() > builder.atlasHeight) {
                throw Exceptions.newIllegalArgumentException("The frame {0} leaves the {1}x{2} atlas.",
                                                             index, builder.atlasWidth, builder.atlasHeight);
            }
        }

        int frameCount = builder.frames.size();
        Map<FrameProperty<?>, FrameValues<?>> frameValues = new IdentityHashMap<>();

        for (Map.Entry<FrameProperty<?>, Map<Integer, Object>> entry : builder.values.entrySet()) {
            FrameProperty<?> property = entry.getKey();
            Object[] array = new Object[frameCount];

            for (Map.Entry<Integer, Object> value : entry.getValue().entrySet()) {
                if (value.getKey() >= frameCount) {
                    throw Exceptions.newIllegalArgumentException("A value of {0} names the frame {1}; the layout has {2}.",
                                                                 property, value.getKey(), frameCount);
                }

                array[value.getKey()] = value.getValue();
            }

            for (int frame = 0; frame < frameCount; frame++) {
                if (array[frame] == null) {
                    array[frame] = property.getDefaultValue();
                }
            }

            frameValues.put(property, new FrameValues<>(property, frameCount, array));
        }

        this.boxWidth  = builder.boxWidth;
        this.boxHeight = builder.boxHeight;

        this.anchorX       = builder.anchorX;
        this.anchorY       = builder.anchorY;
        this.unitsPerPixel = builder.unitsPerPixel;

        this.atlasWidth  = builder.atlasWidth;
        this.atlasHeight = builder.atlasHeight;

        this.frames = List.copyOf(builder.frames);
        this.values = frameValues;
    }

    private SpriteLayout(@NotNull SpriteLayout layout, int unitsPerPixel) {
        this.boxWidth  = layout.boxWidth;
        this.boxHeight = layout.boxHeight;

        this.anchorX       = layout.anchorX;
        this.anchorY       = layout.anchorY;
        this.unitsPerPixel = unitsPerPixel;

        this.atlasWidth  = layout.atlasWidth;
        this.atlasHeight = layout.atlasHeight;

        this.frames = layout.frames;
        this.values = layout.values;
    }

    /**
     * @return the width of the frame box in layout units
     */
    public int getBoxWidth() {
        return this.boxWidth;
    }

    /**
     * @return the height of the frame box in layout units
     */
    public int getBoxHeight() {
        return this.boxHeight;
    }

    /**
     * @return the horizontal position of the anchor relative to the box, in layout units
     */
    public int getAnchorX() {
        return this.anchorX;
    }

    /**
     * @return the vertical position of the anchor relative to the box, in layout units
     */
    public int getAnchorY() {
        return this.anchorY;
    }

    /**
     * @return the layout units per projected pixel at zoom {@code 1}, at least {@code 1}
     */
    public int getUnitsPerPixel() {
        return this.unitsPerPixel;
    }

    /**
     * @return the width of the atlas in layout units, at least {@code 1}
     */
    public int getAtlasWidth() {
        return this.atlasWidth;
    }

    /**
     * @return the height of the atlas in layout units, at least {@code 1}
     */
    public int getAtlasHeight() {
        return this.atlasHeight;
    }

    /**
     * @return the number of frames
     */
    public int getFrameCount() {
        return this.frames.size();
    }

    /**
     * Returns one frame.
     *
     * @param index the frame index, {@code 0} up to {@link #getFrameCount()} minus one
     * @return the frame
     * @throws IndexOutOfBoundsException if the index names no frame
     */
    public @NotNull SpriteFrame getFrame(int index) {
        return this.frames.get(index);
    }

    /**
     * @return the frames in order, unmodifiable
     */
    public @NotNull List<@NotNull SpriteFrame> getFrames() {
        return this.frames;
    }

    /**
     * Returns the values of a property for every frame.
     *
     * @param <T>      the type of the values
     * @param property the property
     * @return the values, the property's default for every frame if the layout has no values of it
     */
    @SuppressWarnings("unchecked")
    public <T> @NotNull FrameValues<T> getValues(@NotNull FrameProperty<T> property) {
        FrameValues<?> frameValues = this.values.get(property);

        return frameValues != null ? (FrameValues<T>) frameValues : new FrameValues<>(property, this.frames.size(), null);
    }

    /**
     * Checks whether the layout has values of a property.
     *
     * @param property the property
     * @return {@code true} if values of the property were set, {@code false} if every frame takes its default
     */
    public boolean hasValues(@NotNull FrameProperty<?> property) {
        return this.values.containsKey(property);
    }


    /**
     * Creates a {@link SpriteLayout} instance with the box, the anchor, the atlas, the frames and the values of this one and other units per
     * pixel, which draws the frames at another size.
     *
     * @param unitsPerPixel the layout units per projected pixel at zoom {@code 1}, at least {@code 1}
     * @return the created {@link SpriteLayout} instance
     * @throws IllegalArgumentException if the value is below {@code 1}
     */
    public @NotNull SpriteLayout withUnitsPerPixel(int unitsPerPixel) {
        if (unitsPerPixel < 1) {
            throw Exceptions.newIllegalArgumentException("A layout has at least one unit per pixel, not {0}.", unitsPerPixel);
        }

        return new SpriteLayout(this, unitsPerPixel);
    }
}
