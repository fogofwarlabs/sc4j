package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Channel;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Swizzle;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.opengl.ARBTextureCompressionBPTC;
import org.lwjgl.opengl.EXTTextureCompressionS3TC;

import java.nio.ByteBuffer;
import java.util.EnumSet;
import java.util.Set;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Maps the engine's render enums to OpenGL constants for the OpenGL calls of the device.
 */
final class GlFormatUtils {
    /**
     * Returns the texel formats a context stores natively: the uncompressed formats and the RGTC block formats of every core context, the S3TC
     * block formats with {@code GL_EXT_texture_compression_s3tc} and BPTC with OpenGL 4.2 or {@code GL_ARB_texture_compression_bptc}.
     *
     * @param s3tc {@code true} if the context has {@code GL_EXT_texture_compression_s3tc}, {@code false} otherwise
     * @param bptc {@code true} if the context has OpenGL 4.2 or {@code GL_ARB_texture_compression_bptc}, {@code false} otherwise
     * @return the formats
     */
    static @NotNull Set<TexelFormat> findNativeFormats(boolean s3tc, boolean bptc) {
        Set<TexelFormat> formats = EnumSet.of(TexelFormat.RGBA8, TexelFormat.R8, TexelFormat.RG8, TexelFormat.RGBA32F,
                                              TexelFormat.BC4, TexelFormat.BC5);

        if (s3tc) {
            formats.add(TexelFormat.BC1);
            formats.add(TexelFormat.BC2);
            formats.add(TexelFormat.BC3);
        }

        if (bptc) {
            formats.add(TexelFormat.BC7);
        }

        return formats;
    }

    /**
     * Returns the sized internal format of a texture format.
     *
     * @param format the texture format
     * @return the OpenGL internal format
     */
    static int toInternalFormat(@NotNull TexelFormat format) {
        return switch (format) {
            case RGBA8 -> GL_RGBA8;
            case R8 -> GL_R8;
            case RG8 -> GL_RG8;
            case RGBA32F -> GL_RGBA32F;
            case BC1 -> EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT1_EXT;
            case BC2 -> EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT3_EXT;
            case BC3 -> EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT5_EXT;
            case BC4 -> GL_COMPRESSED_RED_RGTC1;
            case BC5 -> GL_COMPRESSED_RG_RGTC2;
            case BC7 -> ARBTextureCompressionBPTC.GL_COMPRESSED_RGBA_BPTC_UNORM_ARB;
        };
    }

    /**
     * Returns the pixel transfer format of an uncompressed texture format.
     *
     * @param format the uncompressed texture format
     * @return the OpenGL pixel format
     */
    static int toPixelFormat(@NotNull TexelFormat format) {
        return switch (format) {
            case R8 -> GL_RED;
            case RG8 -> GL_RG;
            default -> GL_RGBA;
        };
    }

    /**
     * Returns the pixel transfer type of an uncompressed texture format.
     *
     * @param format the uncompressed texture format
     * @return the OpenGL component type
     */
    static int toPixelType(@NotNull TexelFormat format) {
        return format == TexelFormat.RGBA32F ? GL_FLOAT : GL_UNSIGNED_BYTE;
    }

    /**
     * Returns the OpenGL blend factor of an engine blend factor.
     *
     * @param factor the blend factor
     * @return the OpenGL blend factor
     */
    static int toBlendFactor(@NotNull BlendFactor factor) {
        return switch (factor) {
            case ZERO -> GL_ZERO;
            case ONE -> GL_ONE;
            case SOURCE_COLOR -> GL_SRC_COLOR;
            case ONE_MINUS_SOURCE_COLOR -> GL_ONE_MINUS_SRC_COLOR;
            case SOURCE_ALPHA -> GL_SRC_ALPHA;
            case ONE_MINUS_SOURCE_ALPHA -> GL_ONE_MINUS_SRC_ALPHA;
            case DESTINATION_COLOR -> GL_DST_COLOR;
            case ONE_MINUS_DESTINATION_COLOR -> GL_ONE_MINUS_DST_COLOR;
            case DESTINATION_ALPHA -> GL_DST_ALPHA;
            case ONE_MINUS_DESTINATION_ALPHA -> GL_ONE_MINUS_DST_ALPHA;
        };
    }

    /**
     * Returns the OpenGL buffer usage hint of a vertex buffer usage.
     *
     * @param usage the vertex buffer usage
     * @return the OpenGL usage hint
     */
    static int toBufferUsage(@NotNull VertexBufferUsage usage) {
        return switch (usage) {
            case STATIC -> GL_STATIC_DRAW;
            case DYNAMIC -> GL_DYNAMIC_DRAW;
            case STREAM -> GL_STREAM_DRAW;
        };
    }

    /**
     * Returns the OpenGL minification filter of a sampling: the filter within a level combined with the mip filter between levels.
     *
     * @param sampling the sampling
     * @return the OpenGL minification filter
     */
    static int toMinificationFilter(@NotNull TextureSampling sampling) {
        boolean linear = sampling.getMinification() == TextureFilter.LINEAR;

        return switch (sampling.getMipFilter()) {
            case NONE -> linear ? GL_LINEAR : GL_NEAREST;
            case NEAREST -> linear ? GL_LINEAR_MIPMAP_NEAREST : GL_NEAREST_MIPMAP_NEAREST;
            case LINEAR -> linear ? GL_LINEAR_MIPMAP_LINEAR : GL_NEAREST_MIPMAP_LINEAR;
        };
    }

    /**
     * Returns the OpenGL swizzle source of a channel.
     *
     * @param channel the channel
     * @return the OpenGL swizzle source
     */
    static int toSwizzleSource(@NotNull Channel channel) {
        return switch (channel) {
            case RED -> GL_RED;
            case GREEN -> GL_GREEN;
            case BLUE -> GL_BLUE;
            case ALPHA -> GL_ALPHA;
            case ZERO -> GL_ZERO;
            case ONE -> GL_ONE;
        };
    }

    /**
     * Sets the filters and wrap of the texture bound to a target of the active texture unit.
     *
     * @param target   the OpenGL texture target
     * @param sampling the sampling
     */
    static void applySampling(int target, @NotNull TextureSampling sampling) {
        int wrap = sampling.getWrap() == TextureWrap.REPEAT ? GL_REPEAT : GL_CLAMP_TO_EDGE;

        glTexParameteri(target, GL_TEXTURE_MIN_FILTER, toMinificationFilter(sampling));
        glTexParameteri(target, GL_TEXTURE_MAG_FILTER, sampling.getMagnification() == TextureFilter.LINEAR ? GL_LINEAR : GL_NEAREST);
        glTexParameteri(target, GL_TEXTURE_WRAP_S, wrap);
        glTexParameteri(target, GL_TEXTURE_WRAP_T, wrap);
    }

    /**
     * Allocates the levels of a layout for the texture bound to a target of the active texture unit with undefined texels, and sets its last
     * level and swizzle.
     *
     * @param target the OpenGL texture target, {@code GL_TEXTURE_2D} or {@code GL_TEXTURE_2D_ARRAY}
     * @param layout the layout
     */
    static void allocateLevels(int target, @NotNull TextureLayout layout) {
        TextureSpec spec = layout.getSpec();
        TexelFormat format = layout.getStoredFormat();
        int internalFormat = toInternalFormat(format);

        for (int level = 0; level < spec.getLevelCount(); level++) {
            int width = spec.getLevelWidth(level);
            int height = spec.getLevelHeight(level);

            if (target == GL_TEXTURE_2D_ARRAY && format.isCompressed()) {
                glCompressedTexImage3D(target, level, internalFormat, width, height, spec.getLayerCount(), 0,
                                       Math.toIntExact(layout.getStoredSize(level) * spec.getLayerCount()), 0L);
            } else if (target == GL_TEXTURE_2D_ARRAY) {
                glTexImage3D(target, level, internalFormat, width, height, spec.getLayerCount(), 0, toPixelFormat(format), toPixelType(format),
                             (ByteBuffer) null);
            } else if (format.isCompressed()) {
                glCompressedTexImage2D(target, level, internalFormat, width, height, 0, Math.toIntExact(layout.getStoredSize(level)), 0L);
            } else {
                glTexImage2D(target, level, internalFormat, width, height, 0, toPixelFormat(format), toPixelType(format), (ByteBuffer) null);
            }
        }

        glTexParameteri(target, GL_TEXTURE_MAX_LEVEL, spec.getLevelCount() - 1);

        Swizzle swizzle = spec.getSwizzle();

        if (!swizzle.equals(Swizzle.IDENTITY)) {
            glTexParameteriv(target, GL_TEXTURE_SWIZZLE_RGBA, new int[]{
                    toSwizzleSource(swizzle.getSource(Channel.RED)), toSwizzleSource(swizzle.getSource(Channel.GREEN)),
                    toSwizzleSource(swizzle.getSource(Channel.BLUE)), toSwizzleSource(swizzle.getSource(Channel.ALPHA))
            });
        }
    }

    /**
     * Checks a write of a rectangle of one level of a layout: the level, the rectangle and, for a compressed stored format, its block
     * boundaries.
     *
     * @param layout the layout
     * @param level  the level
     * @param x      the left texel
     * @param y      the top texel
     * @param width  the width in texels
     * @param height the height in texels
     * @param bytes  the bytes of the texels
     * @return the bytes the rectangle needs in the stored format
     * @throws IllegalArgumentException  if the bytes are fewer than the rectangle needs or a compressed rectangle is not on block boundaries
     * @throws IndexOutOfBoundsException if the level is outside the levels or the rectangle is not inside the level
     */
    static int checkWrite(@NotNull TextureLayout layout, int level, int x, int y, int width, int height, long bytes) {
        TextureSpec spec = layout.getSpec();
        int levelWidth = spec.getLevelWidth(level);
        int levelHeight = spec.getLevelHeight(level);

        if (x < 0 || y < 0 || width < 0 || height < 0 || x + width > levelWidth || y + height > levelHeight) {
            throw Exceptions.newIndexOutOfBoundsException("The rectangle {0}, {1}, {2} by {3} is outside level {4}.", x, y, width, height, level);
        }

        TexelFormat format = layout.getStoredFormat();

        if (!format.isBlockAligned(x, y, width, height, levelWidth, levelHeight)) {
            throw Exceptions.newIllegalArgumentException("The rectangle {0}, {1}, {2} by {3} is not on {4} block boundaries.", x, y, width, height,
                                                         format);
        }

        long size = format.getDataSize(width, height);

        if (bytes < size) {
            throw Exceptions.newIllegalArgumentException("{0} texels of {1} by {2} need {3} bytes, not {4}.", format, width, height, size, bytes);
        }

        return Math.toIntExact(size);
    }

    private GlFormatUtils() {
    }
}
