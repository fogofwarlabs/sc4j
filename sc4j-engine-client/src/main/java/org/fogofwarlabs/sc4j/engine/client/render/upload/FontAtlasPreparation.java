package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSpec;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Channel;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelFormat;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Swizzle;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Prepares the glyph image of a font as one {@link TexelFormat#R8} texture ({@link UploadedTexture}) of coverage bytes, sampled as white with
 * the coverage as alpha ({@link #COVERAGE_SWIZZLE}). {@link PixelFormat#ALPHA_8} pixels give the coverage; {@link PixelFormat#INDEXED_8}
 * pixels other than {@code 0} are fully covered.
 */
public final class FontAtlasPreparation implements GpuPreparation<UploadedTexture> {
    /**
     * The swizzle of a coverage image: white, with the stored byte as alpha.
     */
    public static final @NotNull Swizzle COVERAGE_SWIZZLE = Swizzle.of(Channel.ONE, Channel.ONE, Channel.ONE, Channel.RED);

    private static final byte NO_COVERAGE = 0;
    private static final byte FULL_COVERAGE = (byte) 0xFF;

    /**
     * Uploads the glyph image of a font on the current thread: prepares it and commits it at once, without an upload service.
     *
     * @param device   the device, usable on the current thread
     * @param face     the font
     * @param sampling the sampling of the texture
     * @return the committed texture, closed by the caller
     * @throws IOException if the glyph image cannot be read
     */
    public static @NotNull UploadedTexture upload(@NotNull GraphicsDevice device, @NotNull FontFace face, @NotNull TextureSampling sampling) throws IOException {
        return PrepareUtils.prepareAndCommit(device, new FontAtlasPreparation(face, sampling));
    }

    private static void fillCoverage(@NotNull MemorySegment shades, @NotNull MemorySegment coverage) {
        for (long offset = 0; offset < shades.byteSize(); offset++) {
            byte shade = shades.get(ValueLayout.JAVA_BYTE, offset);

            coverage.set(ValueLayout.JAVA_BYTE, offset, shade == NO_COVERAGE ? NO_COVERAGE : FULL_COVERAGE);
        }
    }


    private final @NotNull FontFace face;
    private final @NotNull TextureSampling sampling;

    /**
     * Creates a {@link FontAtlasPreparation} instance.
     *
     * @param face     the font
     * @param sampling the sampling of the texture
     */
    public FontAtlasPreparation(@NotNull FontFace face, @NotNull TextureSampling sampling) {
        this.face     = face;
        this.sampling = sampling;
    }

    /**
     * Returns the bytes of the glyph image.
     *
     * @return the bytes of level {@code 0} of the glyph image
     */
    @Override
    public long getEstimatedBytes() {
        return this.face.getPixels().getLevel(0).getByteSize();
    }


    /**
     * Prepares the data on a background thread: reads the glyph image, turns {@link PixelFormat#INDEXED_8} shades into coverage, and converts
     * it where the device stores another format. It makes no GPU calls.
     *
     * @param context the context of the preparation: its reads, staging memory and the device's layouts
     * @return the prepared upload
     * @throws IOException if the glyph image cannot be read
     */
    @Override
    public @NotNull GpuPrepared<UploadedTexture> prepare(@NotNull PrepareContext context) throws IOException {
        PixelStorage pixels = this.face.getPixels();
        TextureSpec spec = TextureSpec.of(pixels.getWidth(), pixels.getHeight(), TexelFormat.R8).withSwizzle(COVERAGE_SWIZZLE);
        TextureLayout layout = context.createLayout(spec);
        ByteContent content = pixels.getLevel(0);
        MemorySegment bytes = PrepareUtils.readLevel(context, content);
        long stagedBytes = PrepareUtils.getStagedSize(content);

        if (pixels.getPixelFormat() != PixelFormat.ALPHA_8) {
            // Resident bytes stay as they are, so their coverage goes to staging memory of its own; staged bytes turn into coverage in place.
            MemorySegment coverage = stagedBytes == 0 ? context.allocateStaging(bytes.byteSize()) : bytes;

            fillCoverage(bytes, coverage);

            stagedBytes = coverage.byteSize();
            bytes       = coverage;
        }

        MemorySegment texels = layout.convert(0, bytes, context.getArena());

        return new TexturePrepared(layout, this.sampling, texels, stagedBytes + (layout.isConverted() ? texels.byteSize() : 0));
    }
}
