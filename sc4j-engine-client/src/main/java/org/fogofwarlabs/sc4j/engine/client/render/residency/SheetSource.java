package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Loads the sprite sheet of a {@link ResidentSheet} at its first upload, on a preparation thread and in the context that then reads the sheet's
 * layers, so that a file holding the sheet's geometry and its texels is read once ({@link ContentReadContext#openShared}). The handle exposes the
 * sheet once it is loaded. Sources of different sheets load on several threads at once.
 */
@FunctionalInterface
public interface SheetSource {
    /**
     * Creates a {@link SheetSource} instance of a sheet that is already loaded.
     *
     * @param sheet the sheet
     * @return the created {@link SheetSource} instance
     */
    static @NotNull SheetSource of(@NotNull SpriteSheet sheet) {
        return context -> sheet;
    }


    /**
     * Loads the sheet on a preparation thread, once per source while the load succeeds.
     *
     * @param context the context of the preparation, which then reads the sheet's layers
     * @return the sheet
     * @throws IOException if the sheet cannot be read
     */
    @NotNull SpriteSheet loadSheet(@NotNull ContentReadContext context) throws IOException;
}
