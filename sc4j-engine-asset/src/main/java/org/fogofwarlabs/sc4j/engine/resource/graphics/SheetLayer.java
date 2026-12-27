package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.jetbrains.annotations.NotNull;

/**
 * Holds one layer of a {@link SpriteSheet}: what it means ({@link LayerRole}), its texels ({@link LayerStorage}) and how its stored
 * channels map to the channels its role reads ({@link Swizzle}).
 */
public final class SheetLayer {
    /**
     * Creates a {@link SheetLayer} instance that reads every channel from itself ({@link Swizzle#IDENTITY}).
     *
     * @param role    what the layer means
     * @param storage the texels
     * @return the created {@link SheetLayer} instance
     */
    public static @NotNull SheetLayer of(@NotNull LayerRole role, @NotNull LayerStorage storage) {
        return new SheetLayer(role, storage, Swizzle.IDENTITY);
    }


    private final @NotNull LayerRole role;
    private final @NotNull LayerStorage storage;
    private final @NotNull Swizzle swizzle;

    /**
     * Creates a {@link SheetLayer} instance.
     *
     * @param role    what the layer means
     * @param storage the texels
     * @param swizzle how the stored channels map to the channels the role reads
     */
    public SheetLayer(@NotNull LayerRole role, @NotNull LayerStorage storage, @NotNull Swizzle swizzle) {
        this.role    = role;
        this.storage = storage;
        this.swizzle = swizzle;
    }

    /**
     * @return what the layer means
     */
    public @NotNull LayerRole getRole() {
        return this.role;
    }

    /**
     * @return the texels
     */
    public @NotNull LayerStorage getStorage() {
        return this.storage;
    }

    /**
     * @return how the stored channels map to the channels the role reads
     */
    public @NotNull Swizzle getSwizzle() {
        return this.swizzle;
    }
}
