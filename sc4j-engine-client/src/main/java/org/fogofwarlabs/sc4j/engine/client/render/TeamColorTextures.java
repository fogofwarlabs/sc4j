package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Composes team colours into canvas textures, the one team colour rule of every drawer (pictures, unit and projectile sprites): the team colour
 * is mixed into the colour layer by the mask, {@code rgb = mix(rgb, team, mask / 255)}, and a shadow layer shows as black under the picture.
 * <p>
 * A drawing ({@link #draw(Picture, int, float, float, float, float, float, float, float, float, int)},
 * {@link #draw(SpriteSheet, int, int, float, float, float, float, int)}) on a canvas that draws team colour masks
 * ({@link Canvas#supportsTeamColorMask}) uploads two textures per picture or sprite frame: the composed picture in black where its mask is
 * full, and the mask weighted by the picture's coverage over its shadow; the canvas adds the team colour, so no texture is made per team colour.
 * On another canvas, and for {@link #getTexture}, a picture or sprite frame is composed once per team colour. Every texture is uploaded at its
 * first use and stays until {@link #close()}; finding an uploaded texture allocates nothing.
 */
public final class TeamColorTextures implements AutoCloseable {
    /**
     * The team colour of a texture that shows no player: a mask, if any, mixes in black.
     */
    public static final int NO_TEAM_COLOR = 0;

    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;
    private static final int BLUE_SHIFT = 0;
    private static final int ALPHA_SHIFT = 24;
    private static final int CHANNEL_MASK = 0xFF;
    private static final int RGB_MASK = 0xFFFFFF;
    private static final int OPAQUE_ALPHA = 0xFF000000;
    private static final int HALF = 2;

    private static final int PICTURE_FRAME = 0;
    private static final int PICTURE_FRAME_COUNT = 1;

    /**
     * The team colours a frame holds composed textures for before its tables grow.
     */
    private static final int INITIAL_COLOR_CAPACITY = 4;
    private static final int GROWTH_FACTOR = 2;

    /**
     * Holds the textures of one picture or sprite frame: the composed texture per team colour, searched in order since a game shows few team
     * colours, and the mask texture of the masked drawing.
     */
    private static final class FrameTextures {
        private int @NotNull [] colors;
        private @Nullable Texture @NotNull [] textures;
        private int count;

        private @Nullable Texture mask;

        private FrameTextures() {
            this.colors   = new int[INITIAL_COLOR_CAPACITY];
            this.textures = new Texture[INITIAL_COLOR_CAPACITY];
            this.count    = 0;

            this.mask = null;
        }

        private @Nullable Texture find(int teamColor) {
            for (int index = 0; index < this.count; index++) {
                if (this.colors[index] == teamColor) {
                    return this.textures[index];
                }
            }

            return null;
        }

        private void add(int teamColor, @NotNull Texture texture) {
            if (this.count == this.colors.length) {
                this.colors   = Arrays.copyOf(this.colors, this.count * GROWTH_FACTOR);
                this.textures = Arrays.copyOf(this.textures, this.count * GROWTH_FACTOR);
            }

            this.colors[this.count]   = teamColor;
            this.textures[this.count] = texture;
            this.count++;
        }

        private void close() {
            for (int index = 0; index < this.count; index++) {
                Texture texture = this.textures[index];

                if (texture != null) {
                    IgnoreException.execute(
                            texture::close
                    );
                }
            }

            Texture maskTexture = this.mask;

            if (maskTexture != null) {
                IgnoreException.execute(
                        maskTexture::close
                );
            }
        }
    }

    /**
     * Mixes a team colour into the colour channels of a pixel.
     *
     * @param color     the pixel, packed {@code 0xAARRGGBB} or {@code 0xRRGGBB}; its alpha is ignored
     * @param teamColor the team colour, packed {@code 0xRRGGBB}
     * @param mask      the mask value, {@code 0} (the pixel's colour) up to {@code 255} (the team colour)
     * @return the mixed colour, packed {@code 0xRRGGBB}
     */
    public static int mix(int color, int teamColor, int mask) {
        if (mask == 0) {
            return color & RGB_MASK;
        }

        return mixChannel(color, teamColor, RED_SHIFT, mask) << RED_SHIFT |
               mixChannel(color, teamColor, GREEN_SHIFT, mask) << GREEN_SHIFT |
               mixChannel(color, teamColor, BLUE_SHIFT, mask);
    }

    private static int mixChannel(int color, int teamColor, int shift, int mask) {
        int value = color >>> shift & CHANNEL_MASK;
        int team = teamColor >>> shift & CHANNEL_MASK;

        return (value * (CHANNEL_MASK - mask) + team * mask + CHANNEL_MASK / HALF) / CHANNEL_MASK;
    }

    /**
     * Composes the pixels of an image in a team colour: the colour layer with the team colour mixed in by the mask, over the shadow layer as
     * black.
     *
     * @param color     the colour layer, packed {@code 0xAARRGGBB}
     * @param mask      the team colour mask layer, or {@code null} for none
     * @param shadow    the shadow layer of alpha values, or {@code null} for none
     * @param offset    the index of the image's first pixel in the layers
     * @param length    the number of pixels of the image
     * @param teamColor the team colour, packed {@code 0xRRGGBB}
     * @return the composed pixels, packed {@code 0xAARRGGBB}
     */
    public static int @NotNull [] compose(@NotNull PixelLayer color, @Nullable PixelLayer mask, @Nullable PixelLayer shadow,
                                          int offset, int length,
                                          int teamColor) {
        int[] pixels = new int[length];

        for (int index = 0; index < length; index++) {
            int pixel = color.getValue(offset + index);
            int alpha = pixel >>> ALPHA_SHIFT;
            int shadowAlpha = shadow != null ? shadow.getValue(offset + index) : 0;

            if (alpha == 0) {
                pixels[index] = shadowAlpha << ALPHA_SHIFT;

                continue;
            }

            int maskValue = mask != null ? mask.getValue(offset + index) : 0;
            int rgb = mix(pixel, teamColor, maskValue);
            // The picture is drawn over its shadow: the shadow shows through a translucent pixel as black.
            int covered = alpha + shadowAlpha * (CHANNEL_MASK - alpha) / CHANNEL_MASK;
            int red = (rgb >>> RED_SHIFT & CHANNEL_MASK) * alpha / covered;
            int green = (rgb >>> GREEN_SHIFT & CHANNEL_MASK) * alpha / covered;
            int blue = (rgb & CHANNEL_MASK) * alpha / covered;

            pixels[index] = covered << ALPHA_SHIFT | red << RED_SHIFT | green << GREEN_SHIFT | blue;
        }

        return pixels;
    }

    /**
     * Composes the mask pixels of the masked drawing as opaque gray: the weight of the team colour, the mask value scaled by the share of the
     * picture in the pixel's coverage over its shadow, so that the canvas's sum with the picture composed in black
     * ({@link Canvas#drawTexture(Texture, Texture, int, float, float, float, float, float, float, float, float, int)}) gives the colour of
     * {@link #compose}.
     */
    private static int @NotNull [] composeMask(@NotNull PixelLayer color, @NotNull PixelLayer mask, @Nullable PixelLayer shadow,
                                               int offset, int length) {
        int[] pixels = new int[length];

        for (int index = 0; index < length; index++) {
            int alpha = color.getValue(offset + index) >>> ALPHA_SHIFT;
            int shadowAlpha = shadow != null ? shadow.getValue(offset + index) : 0;
            int weight = 0;

            if (alpha != 0) {
                int covered = alpha + shadowAlpha * (CHANNEL_MASK - alpha) / CHANNEL_MASK;

                weight = mask.getValue(offset + index) * alpha / covered;
            }

            pixels[index] = OPAQUE_ALPHA | weight << RED_SHIFT | weight << GREEN_SHIFT | weight;
        }

        return pixels;
    }


    private final @NotNull Canvas canvas;

    private final @NotNull Map<@NotNull Object, @Nullable FrameTextures @NotNull []> textures;

    /**
     * Creates an empty {@link TeamColorTextures} instance.
     *
     * @param canvas the canvas the textures are uploaded to and drawn on
     */
    public TeamColorTextures(@NotNull Canvas canvas) {
        this.canvas = canvas;

        this.textures = new IdentityHashMap<>();
    }

    /**
     * Returns the texture of a picture composed in a team colour, composing and uploading it at the first call.
     *
     * @param picture   the picture
     * @param teamColor the team colour, packed {@code 0xRRGGBB}; ignored for a picture without team colour mask
     * @return the texture, owned by this instance
     */
    public @NotNull Texture getTexture(@NotNull Picture picture, int teamColor) {
        PixelLayer mask = picture.getTeamMask();
        FrameTextures frame = this.findFrame(picture, PICTURE_FRAME_COUNT, PICTURE_FRAME);

        return this.getComposedTexture(frame, picture.getColor(), mask, null, 0, picture.getWidth(), picture.getHeight(),
                                       mask != null ? teamColor & RGB_MASK : NO_TEAM_COLOR);
    }

    /**
     * Returns the texture of a sprite sheet frame composed in a team colour, composing and uploading it at the first call.
     *
     * @param sheet      the sprite sheet
     * @param frameIndex the frame's index in the sheet
     * @param teamColor  the team colour, packed {@code 0xRRGGBB}, or {@link #NO_TEAM_COLOR}; ignored for a sheet without team colour mask
     * @return the texture, owned by this instance
     * @throws IndexOutOfBoundsException if the sheet has no such frame
     */
    public @NotNull Texture getTexture(@NotNull SpriteSheet sheet, int frameIndex, int teamColor) {
        PixelLayer mask = sheet.getTeamMask();
        FrameTextures frame = this.findFrame(sheet, sheet.getFrameCount(), frameIndex);
        SpriteFrame spriteFrame = sheet.getFrame(frameIndex);

        return this.getComposedTexture(frame, sheet.getColor(), mask, sheet.getShadow(),
                                       spriteFrame.getPixelOffset(), spriteFrame.getWidth(), spriteFrame.getHeight(),
                                       mask != null ? teamColor & RGB_MASK : NO_TEAM_COLOR);
    }

    private @NotNull Texture getComposedTexture(@NotNull FrameTextures frame,
                                                @NotNull PixelLayer color, @Nullable PixelLayer mask, @Nullable PixelLayer shadow,
                                                int offset, int width, int height,
                                                int teamColor) {
        Texture texture = frame.find(teamColor);

        if (texture == null) {
            texture = this.canvas.uploadTexture(width, height, compose(color, mask, shadow, offset, width * height, teamColor));
            frame.add(teamColor, texture);
        }

        return texture;
    }

    private @NotNull Texture getMaskTexture(@NotNull FrameTextures frame,
                                            @NotNull PixelLayer color, @NotNull PixelLayer mask, @Nullable PixelLayer shadow,
                                            int offset, int width, int height) {
        Texture texture = frame.mask;

        if (texture == null) {
            texture    = this.canvas.uploadTexture(width, height, composeMask(color, mask, shadow, offset, width * height));
            frame.mask = texture;
        }

        return texture;
    }

    private @NotNull FrameTextures findFrame(@NotNull Object source, int frameCount, int frameIndex) {
        if (frameIndex < 0 || frameIndex >= frameCount) {
            throw Exceptions.newIndexOutOfBoundsException("The sheet has no frame {0}.", frameIndex);
        }

        FrameTextures[] frames = this.textures.get(source);

        if (frames == null) {
            frames = new FrameTextures[frameCount];
            this.textures.put(source, frames);
        }

        FrameTextures frame = frames[frameIndex];

        if (frame == null) {
            frame              = new FrameTextures();
            frames[frameIndex] = frame;
        }

        return frame;
    }


    /**
     * Draws part of a picture in a team colour on the canvas of this instance: through the picture's mask where the canvas draws team colour
     * masks, as the picture composed in the team colour otherwise.
     *
     * @param picture   the picture
     * @param teamColor the team colour, packed {@code 0xRRGGBB}, or {@link #NO_TEAM_COLOR}; ignored for a picture without team colour mask
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the drawn width
     * @param height    the drawn height
     * @param left      the left texture coordinate, {@code 0} to {@code 1}
     * @param top       the top texture coordinate
     * @param right     the right texture coordinate
     * @param bottom    the bottom texture coordinate
     * @param color     the packed {@code 0xRRGGBBAA} colour multiplied with the picture
     */
    public void draw(@NotNull Picture picture, int teamColor,
                     float x, float y, float width, float height,
                     float left, float top, float right, float bottom,
                     int color) {
        PixelLayer mask = picture.getTeamMask();

        if (mask == null || !this.canvas.supportsTeamColorMask()) {
            this.canvas.drawTexture(this.getTexture(picture, teamColor), x, y, width, height, left, top, right, bottom, color);

            return;
        }

        FrameTextures frame = this.findFrame(picture, PICTURE_FRAME_COUNT, PICTURE_FRAME);
        Texture texture = this.getComposedTexture(frame, picture.getColor(), mask, null, 0, picture.getWidth(), picture.getHeight(),
                                                  NO_TEAM_COLOR);
        Texture maskTexture = this.getMaskTexture(frame, picture.getColor(), mask, null, 0, picture.getWidth(), picture.getHeight());

        this.canvas.drawTexture(texture, maskTexture, teamColor & RGB_MASK, x, y, width, height, left, top, right, bottom, color);
    }

    /**
     * Draws a whole sprite sheet frame in a team colour on the canvas of this instance: through the sheet's mask where the canvas draws team
     * colour masks, as the frame composed in the team colour otherwise.
     *
     * @param sheet      the sprite sheet
     * @param frameIndex the frame's index in the sheet
     * @param teamColor  the team colour, packed {@code 0xRRGGBB}, or {@link #NO_TEAM_COLOR}; ignored for a sheet without team colour mask
     * @param x          the left coordinate
     * @param y          the top coordinate
     * @param width      the drawn width
     * @param height     the drawn height
     * @param color      the packed {@code 0xRRGGBBAA} colour multiplied with the frame
     * @throws IndexOutOfBoundsException if the sheet has no such frame
     */
    public void draw(@NotNull SpriteSheet sheet, int frameIndex, int teamColor, float x, float y, float width, float height, int color) {
        PixelLayer mask = sheet.getTeamMask();

        if (mask == null || !this.canvas.supportsTeamColorMask()) {
            this.canvas.drawTexture(this.getTexture(sheet, frameIndex, teamColor), x, y, width, height, color);

            return;
        }

        FrameTextures frame = this.findFrame(sheet, sheet.getFrameCount(), frameIndex);
        SpriteFrame spriteFrame = sheet.getFrame(frameIndex);
        int offset = spriteFrame.getPixelOffset();
        Texture texture = this.getComposedTexture(frame, sheet.getColor(), mask, sheet.getShadow(),
                                                  offset, spriteFrame.getWidth(), spriteFrame.getHeight(),
                                                  NO_TEAM_COLOR);
        Texture maskTexture = this.getMaskTexture(frame, sheet.getColor(), mask, sheet.getShadow(),
                                                  offset, spriteFrame.getWidth(), spriteFrame.getHeight());

        this.canvas.drawTexture(texture, maskTexture, teamColor & RGB_MASK, x, y, width, height, 0, 0, 1, 1, color);
    }


    /**
     * Disposes resources: releases the uploaded textures.
     */
    @Override
    public void close() {
        for (FrameTextures[] frames : this.textures.values()) {
            for (FrameTextures frame : frames) {
                if (frame != null) {
                    frame.close();
                }
            }
        }

        this.textures.clear();
    }
}
