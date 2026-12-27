package org.fogofwarlabs.sc4j.engine.resource.graphics.build;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.*;

/**
 * Builds a {@link SpriteSheet} from whole frames of pixels: every frame gives one {@link PixelStorage} per role, each the size of the frame
 * box, with texels in layout units. The builder optionally cuts each frame to its visible box, places frames with the same pixels once and
 * packs the frames into one atlas per role with an {@link AtlasPacker}. The layers are in role name order.
 * <p>
 * A texel is visible when a layer of a {@link RoleKind#COLOR} role with alpha shows it (alpha above {@code 0}) or a layer of a
 * {@link RoleKind#SCALAR} role has a value above {@code 0} there. Palette indices and {@link RoleKind#DATA} layers do not make a texel visible;
 * a frame without layers that do is not cut. A mod that wants compressed layers replaces the built layers with its own blocks
 * ({@link SpriteSheet#withLayer}); the engine has no encoder.
 */
public final class SpriteSheetBuilder {
    /**
     * The largest atlas width and height of the default packer.
     */
    private static final int DEFAULT_MAXIMUM_EXTENT = 16384;

    private static final int RGBA_ALPHA_OFFSET = 3;

    private static final @NotNull Comparator<LayerRole> ROLE_ORDER = Comparator.comparing(LayerRole::getName)
                                                                               .thenComparing(LayerRole::getKind);

    /**
     * Holds the stored rectangle of one frame relative to the frame box.
     */
    private static final class Box {
        private final int left;
        private final int top;
        private final int width;
        private final int height;

        private Box(int left, int top, int width, int height) {
            this.left   = left;
            this.top    = top;
            this.width  = width;
            this.height = height;
        }

        private boolean isEmpty() {
            return this.width == 0 || this.height == 0;
        }
    }

    /**
     * Holds the bytes of one frame's stored rectangle, per role in layer order, as the content key of its atlas place.
     */
    private static final class FramePixels {
        private final int width;
        private final int height;
        private final byte @NotNull [] @NotNull [] layers;

        private FramePixels(int width, int height, byte @NotNull [] @NotNull [] layers) {
            this.width  = width;
            this.height = height;
            this.layers = layers;
        }

        /**
         * Indicates whether some other object is "equal to" this one.
         *
         * @param other the reference object with which to compare
         * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
         * @implSpec Two frame pixels are equal when they have the same size and the same bytes in every layer.
         */
        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof FramePixels pixels &&
                   this.width == pixels.width && this.height == pixels.height && Arrays.deepEquals(this.layers, pixels.layers);
        }

        /**
         * Returns a hash code value for the object.
         *
         * @return a hash code value for this object
         * @implSpec Returns the deep hash code of the layer bytes, consistent with {@link #equals(Object)}.
         */
        @Override
        public int hashCode() {
            return Arrays.deepHashCode(this.layers);
        }
    }

    /**
     * Creates a {@link SpriteSheetBuilder} instance without frames, one unit per pixel, the default packer and without cutting.
     *
     * @param boxWidth  the width of the frame box in layout units, at least {@code 1}
     * @param boxHeight the height of the frame box in layout units, at least {@code 1}
     * @param anchorX   the horizontal position of the anchor relative to the box
     * @param anchorY   the vertical position of the anchor relative to the box
     * @return the created {@link SpriteSheetBuilder} instance
     * @throws IllegalArgumentException if the box is empty
     */
    public static @NotNull SpriteSheetBuilder create(int boxWidth, int boxHeight, int anchorX, int anchorY) {
        if (boxWidth < 1 || boxHeight < 1) {
            throw Exceptions.newIllegalArgumentException("The frame box must not be empty: {0}x{1}", boxWidth, boxHeight);
        }

        return new SpriteSheetBuilder(boxWidth, boxHeight, anchorX, anchorY);
    }

    @SuppressWarnings("unchecked")
    private static <T> void setLayoutValue(@NotNull SpriteLayout.Builder layout, @NotNull FrameProperty<T> property, int frame, @NotNull Object value) {
        layout.setValue(property, frame, (T) value);
    }

    private static @NotNull MemorySegment requireSegment(@NotNull PixelStorage storage) {
        MemorySegment segment = storage.getLevel(0).findSegment();

        if (segment == null) {
            throw Exceptions.newIllegalStateException("The pixels of a frame are not resident.");
        }

        return segment;
    }

    /**
     * Checks whether a layer decides which texels are visible: a layer of a scalar role, or of a colour role with alpha.
     */
    private static boolean decidesVisibility(@NotNull LayerRole role, @NotNull PixelStorage storage) {
        return role.getKind() == RoleKind.SCALAR || role.getKind() == RoleKind.COLOR && storage.getPixelFormat() == PixelFormat.RGBA_8888;
    }

    /**
     * Checks whether a layer shows a texel: alpha above {@code 0} for a colour layer, any byte above {@code 0} for a scalar layer.
     */
    private static boolean showsTexel(@NotNull LayerRole role, @NotNull PixelStorage storage, long texel) {
        if (!decidesVisibility(role, storage)) {
            return false;
        }

        MemorySegment segment = requireSegment(storage);
        int unitBytes = storage.getTexelFormat().getUnitBytes();
        long offset = texel * unitBytes;

        if (role.getKind() == RoleKind.COLOR) {
            return segment.get(ValueLayout.JAVA_BYTE, offset + RGBA_ALPHA_OFFSET) != 0;
        }

        for (int index = 0; index < unitBytes; index++) {
            if (segment.get(ValueLayout.JAVA_BYTE, offset + index) != 0) {
                return true;
            }
        }

        return false;
    }


    private final int boxWidth;
    private final int boxHeight;
    private final int anchorX;
    private final int anchorY;

    private int unitsPerPixel;
    private @NotNull AtlasPacker packer;
    private boolean trimmed;

    private final @NotNull List<@NotNull Map<@NotNull LayerRole, @NotNull PixelStorage>> frames;
    private final @NotNull Map<@NotNull FrameProperty<?>, @NotNull Map<@NotNull Integer, @NotNull Object>> values;

    private SpriteSheetBuilder(int boxWidth, int boxHeight, int anchorX, int anchorY) {
        this.boxWidth  = boxWidth;
        this.boxHeight = boxHeight;
        this.anchorX   = anchorX;
        this.anchorY   = anchorY;

        this.unitsPerPixel = 1;
        this.packer        = new AtlasPacker(DEFAULT_MAXIMUM_EXTENT, DEFAULT_MAXIMUM_EXTENT, 1, 0);
        this.trimmed       = false;

        this.frames = new ArrayList<>();
        this.values = new IdentityHashMap<>();
    }

    /**
     * Sets how many layout units make one projected pixel at zoom {@code 1}, by default {@code 1}.
     *
     * @param unitsPerPixel the layout units per pixel, at least {@code 1}
     * @return this instance for chaining
     * @throws IllegalArgumentException if the value is below {@code 1}
     */
    public @NotNull SpriteSheetBuilder setUnitsPerPixel(int unitsPerPixel) {
        if (unitsPerPixel < 1) {
            throw Exceptions.newIllegalArgumentException("A layout has at least one unit per pixel, not {0}.", unitsPerPixel);
        }

        this.unitsPerPixel = unitsPerPixel;

        return this;
    }

    /**
     * Sets the packer of the atlas, by default {@value #DEFAULT_MAXIMUM_EXTENT} by {@value #DEFAULT_MAXIMUM_EXTENT} units without alignment
     * and padding.
     *
     * @param packer the packer
     * @return this instance for chaining
     */
    public @NotNull SpriteSheetBuilder setPacker(@NotNull AtlasPacker packer) {
        this.packer = packer;

        return this;
    }

    /**
     * Sets whether every frame is cut to its visible box, by default not.
     *
     * @param trimmed {@code true} to cut every frame to its visible box, {@code false} to store whole frame boxes
     * @return this instance for chaining
     */
    public @NotNull SpriteSheetBuilder setTrimmed(boolean trimmed) {
        this.trimmed = trimmed;

        return this;
    }

    /**
     * Adds a frame after the frames added before. Every frame has the roles of the first frame with the same pixel formats.
     *
     * @param layers the pixels of each role, each the size of the frame box with level {@code 0} resident, copied at {@link #build()}
     * @return this instance for chaining
     * @throws IllegalArgumentException if a storage has another size than the box or is not resident, palette indices are given for a role not of {@link RoleKind#COLOR}, or the roles or formats differ from the first frame
     */
    public @NotNull SpriteSheetBuilder addFrame(@NotNull Map<@NotNull LayerRole, @NotNull PixelStorage> layers) {
        if (layers.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A frame has at least one layer.");
        }

        Map<LayerRole, PixelStorage> first = this.frames.isEmpty() ? null : this.frames.getFirst();

        for (Map.Entry<LayerRole, PixelStorage> entry : layers.entrySet()) {
            LayerRole role = entry.getKey();
            PixelStorage storage = entry.getValue();

            if (storage.getWidth() != this.boxWidth || storage.getHeight() != this.boxHeight || storage.getLevel(0).findSegment() == null) {
                throw Exceptions.newIllegalArgumentException("The {0} pixels of frame {1} are not resident {2}x{3} pixels.",
                                                             role, this.frames.size(), this.boxWidth, this.boxHeight);
            }

            if (storage.getPixelFormat() == PixelFormat.INDEXED_8 && role.getKind() != RoleKind.COLOR) {
                throw Exceptions.newIllegalArgumentException("The {0} pixels of frame {1} are palette indices; only colour roles store them.",
                                                             role, this.frames.size());
            }

            PixelStorage expected = first != null ? first.get(role) : null;

            if (first != null && (expected == null || expected.getPixelFormat() != storage.getPixelFormat())) {
                throw Exceptions.newIllegalArgumentException("The {0} pixels of frame {1} do not match the first frame.", role, this.frames.size());
            }
        }

        if (first != null && first.size() != layers.size()) {
            throw Exceptions.newIllegalArgumentException("The frame {0} has other roles than the first frame.", this.frames.size());
        }

        this.frames.add(new IdentityHashMap<>(layers));

        return this;
    }

    /**
     * Sets the value of a frame property for one frame; the frames without a value take the property's default.
     *
     * @param <T>      the type of the value
     * @param property the property
     * @param frame    the frame index, a frame added before {@link #build()}
     * @param value    the value
     * @return this instance for chaining
     * @throws IllegalArgumentException if the frame index is negative
     */
    public <T> @NotNull SpriteSheetBuilder setValue(@NotNull FrameProperty<T> property, int frame, @NotNull T value) {
        if (frame < 0) {
            throw Exceptions.newIllegalArgumentException("No frame {0}.", frame);
        }

        this.values.computeIfAbsent(property, ignored -> new HashMap<>()).put(frame, property.getType().cast(value));

        return this;
    }


    /**
     * Builds a {@link SpriteSheet} instance of the frames added so far: cuts them if set, places equal frames once and packs them.
     *
     * @return the built {@link SpriteSheet} instance
     * @throws IllegalStateException    if no frame was added
     * @throws IllegalArgumentException if the frames do not fit the packer's atlas or a value names no frame
     */
    public @NotNull SpriteSheet build() {
        if (this.frames.isEmpty()) {
            throw Exceptions.newIllegalStateException("A sprite sheet has at least one frame.");
        }

        List<LayerRole> roles = new ArrayList<>(this.frames.getFirst().keySet());

        roles.sort(ROLE_ORDER);

        int frameCount = this.frames.size();
        Box[] boxes = new Box[frameCount];
        List<AtlasRequest> requests = new ArrayList<>(frameCount);

        for (int frame = 0; frame < frameCount; frame++) {
            Map<LayerRole, PixelStorage> layers = this.frames.get(frame);
            Box box = this.trimmed ? this.findVisibleBox(layers) : new Box(0, 0, this.boxWidth, this.boxHeight);
            byte[][] bytes = new byte[roles.size()][];

            for (int index = 0; index < roles.size(); index++) {
                bytes[index] = this.copyRectangle(layers.get(roles.get(index)), box);
            }

            boxes[frame] = box;
            requests.add(new AtlasRequest(box.width, box.height, box.isEmpty() ? null : new FramePixels(box.width, box.height, bytes)));
        }

        AtlasPlan plan = this.packer.pack(requests);
        SpriteLayout.Builder layout = SpriteLayout.builder(this.boxWidth, this.boxHeight, plan.getWidth(), plan.getHeight())
                                                  .setAnchor(this.anchorX, this.anchorY)
                                                  .setUnitsPerPixel(this.unitsPerPixel);

        for (int frame = 0; frame < frameCount; frame++) {
            Box box = boxes[frame];

            layout.addFrame(box.isEmpty() ? new SpriteFrame(0, 0, 0, 0, 0, 0)
                                          : new SpriteFrame(box.left, box.top, box.width, box.height, plan.getX(frame), plan.getY(frame)));
        }

        for (Map.Entry<FrameProperty<?>, Map<Integer, Object>> entry : this.values.entrySet()) {
            for (Map.Entry<Integer, Object> value : entry.getValue().entrySet()) {
                setLayoutValue(layout, entry.getKey(), value.getKey(), value.getValue());
            }
        }

        List<SheetLayer> layers = new ArrayList<>(roles.size());

        for (LayerRole role : roles) {
            layers.add(SheetLayer.of(role, this.createAtlas(role, boxes, plan)));
        }

        return new SpriteSheet(layout.build(), layers);
    }

    /**
     * Copies the stored rectangle of every frame of one role to its place in a new atlas.
     */
    private @NotNull PixelStorage createAtlas(@NotNull LayerRole role, @NotNull Box @NotNull [] boxes, @NotNull AtlasPlan plan) {
        PixelFormat format = this.frames.getFirst().get(role).getPixelFormat();
        int unitBytes = format.getTexelFormat().getUnitBytes();
        byte[] atlas = new byte[Math.multiplyExact(Math.multiplyExact(plan.getWidth(), plan.getHeight()), unitBytes)];

        for (int frame = 0; frame < boxes.length; frame++) {
            Box box = boxes[frame];
            MemorySegment source = requireSegment(this.frames.get(frame).get(role));

            for (int row = 0; row < box.height; row++) {
                long sourceOffset = ((long) (box.top + row) * this.boxWidth + box.left) * unitBytes;
                int targetOffset = ((plan.getY(frame) + row) * plan.getWidth() + plan.getX(frame)) * unitBytes;

                MemorySegment.copy(source, ValueLayout.JAVA_BYTE, sourceOffset, atlas, targetOffset, box.width * unitBytes);
            }
        }

        return PixelStorage.of(format, plan.getWidth(), plan.getHeight(), List.of(ByteContent.wrap(MemorySegment.ofArray(atlas))));
    }

    /**
     * Finds the box of a frame's visible texels: the whole frame box if no layer decides visibility, an empty box if nothing is visible.
     */
    private @NotNull Box findVisibleBox(@NotNull Map<@NotNull LayerRole, @NotNull PixelStorage> layers) {
        boolean decided = false;

        for (Map.Entry<LayerRole, PixelStorage> entry : layers.entrySet()) {
            decided |= decidesVisibility(entry.getKey(), entry.getValue());
        }

        if (!decided) {
            return new Box(0, 0, this.boxWidth, this.boxHeight);
        }

        int left = this.boxWidth;
        int top = this.boxHeight;
        int right = 0;
        int bottom = 0;

        for (int y = 0; y < this.boxHeight; y++) {
            for (int x = 0; x < this.boxWidth; x++) {
                long texel = (long) y * this.boxWidth + x;

                for (Map.Entry<LayerRole, PixelStorage> entry : layers.entrySet()) {
                    if (showsTexel(entry.getKey(), entry.getValue(), texel)) {
                        left   = Math.min(left, x);
                        top    = Math.min(top, y);
                        right  = Math.max(right, x + 1);
                        bottom = Math.max(bottom, y + 1);

                        break;
                    }
                }
            }
        }

        return right > left ? new Box(left, top, right - left, bottom - top) : new Box(0, 0, 0, 0);
    }

    private byte @NotNull [] copyRectangle(@NotNull PixelStorage storage, @NotNull Box box) {
        int unitBytes = storage.getTexelFormat().getUnitBytes();
        byte[] bytes = new byte[box.width * box.height * unitBytes];
        MemorySegment segment = requireSegment(storage);

        for (int row = 0; row < box.height; row++) {
            long offset = ((long) (box.top + row) * this.boxWidth + box.left) * unitBytes;

            MemorySegment.copy(segment, ValueLayout.JAVA_BYTE, offset, bytes, row * box.width * unitBytes, box.width * unitBytes);
        }

        return bytes;
    }
}
