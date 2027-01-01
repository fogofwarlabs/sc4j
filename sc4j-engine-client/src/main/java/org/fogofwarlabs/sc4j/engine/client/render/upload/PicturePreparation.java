package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSpec;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TeamColorComposer;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Prepares a picture as one {@link TexelFormat#RGBA8} texture ({@link UploadedTexture}): its colour layer as it is, or, for a picture with
 * a team colour mask, composed in a team colour ({@link TeamColorComposer}).
 */
public final class PicturePreparation implements GpuPreparation<UploadedTexture> {
    private static final int PICTURE_FRAME = 0;
    private static final int RGBA_BYTES = 4;

    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;
    private static final int GREEN_OFFSET = 1;
    private static final int BLUE_OFFSET = 2;
    private static final int ALPHA_OFFSET = 3;

    private final @NotNull Picture picture;
    private final int teamColor;
    private final @NotNull TextureSampling sampling;

    /**
     * Creates a {@link PicturePreparation} instance.
     *
     * @param picture   the picture
     * @param teamColor the team colour, packed {@code 0xRRGGBBAA} with its alpha ignored; ignored for a picture without team colour mask
     * @param sampling  the sampling of the texture
     */
    public PicturePreparation(@NotNull Picture picture, int teamColor, @NotNull TextureSampling sampling) {
        this.picture   = picture;
        this.teamColor = teamColor;
        this.sampling  = sampling;
    }

    /**
     * Returns the bytes of the picture's colour texels.
     *
     * @return the bytes of the picture in {@link TexelFormat#RGBA8}
     */
    @Override
    public long getEstimatedBytes() {
        return TexelFormat.RGBA8.getDataSize(this.picture.getWidth(), this.picture.getHeight());
    }


    /**
     * Prepares the data on a background thread: reads the colour layer, composes it in the team colour where the picture has a mask, and
     * converts it where the device stores another format. It makes no GPU calls.
     *
     * @param context the context of the preparation: its reads, staging memory and the device's layouts
     * @return the prepared upload
     * @throws IOException if a layer cannot be read
     */
    @Override
    public @NotNull GpuPrepared<UploadedTexture> prepare(@NotNull PrepareContext context) throws IOException {
        int width = this.picture.getWidth();
        int height = this.picture.getHeight();
        TextureLayout layout = context.createLayout(TextureSpec.of(width, height, TexelFormat.RGBA8));
        MemorySegment requested;
        long stagedBytes;

        if (this.picture.findTeamMask() == null) {
            PixelStorage color = this.picture.getColor();
            ByteContent content = color.getLevel(0);

            requested   = PrepareUtils.readLevel(context, content);
            stagedBytes = PrepareUtils.getStagedSize(content);
        } else {
            int[] argb = new int[width * height];

            TeamColorComposer.composeArgb(this.picture.getSheet(), PICTURE_FRAME, this.teamColor, argb, 0);

            requested   = context.allocateStaging((long) argb.length * RGBA_BYTES);
            stagedBytes = requested.byteSize();

            for (int index = 0; index < argb.length; index++) {
                int pixel = argb[index];
                long offset = (long) index * RGBA_BYTES;

                requested.set(ValueLayout.JAVA_BYTE, offset, (byte) (pixel >>> RED_SHIFT));
                requested.set(ValueLayout.JAVA_BYTE, offset + GREEN_OFFSET, (byte) (pixel >>> GREEN_SHIFT));
                requested.set(ValueLayout.JAVA_BYTE, offset + BLUE_OFFSET, (byte) pixel);
                requested.set(ValueLayout.JAVA_BYTE, offset + ALPHA_OFFSET, (byte) (pixel >>> ALPHA_SHIFT));
            }
        }

        MemorySegment texels = layout.convert(0, requested, context.getArena());

        return new TexturePrepared(layout, this.sampling, texels, stagedBytes + (layout.isConverted() ? texels.byteSize() : 0));
    }
}
