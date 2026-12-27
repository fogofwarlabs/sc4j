package org.fogofwarlabs.sc4j.engine.client.render.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.material.DrawStage;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one sprite draw for {@link Canvas#drawSprite}: a frame of uploaded sheet textures, the material it is drawn with, and where and how its
 * quad is placed ({@link SpritePlacement}). A draw is mutable and reused, so drawing allocates nothing; {@link #reset()} returns it to the
 * defaults.
 * <p>
 * The quad's anchor is the sheet's anchor, at the position in drawing coordinates. The drawn part is the frame's stored rectangle, or a source
 * region of it, at the pixels per layout unit, or stretched to a destination size. The quad is mirrored about the anchor when flipped, then
 * rotated about the anchor. Colours are packed {@code 0xRRGGBBAA}.
 */
public final class SpriteDraw {
    /**
     * The tint that draws a sprite as it is.
     */
    public static final int OPAQUE_WHITE = 0xFFFFFFFF;
    /**
     * The team colour of a draw that shows no player: a team mask, if any, mixes in black.
     */
    public static final int NO_TEAM_COLOR = 0x000000FF;
    /**
     * The shadow colour of a new draw: black, its alpha the shadow's coverage.
     */
    public static final int DEFAULT_SHADOW_COLOR = 0x000000FF;

    private @Nullable SheetTextures textures;
    private int frame;
    private @NotNull SpriteMaterial material;
    private @Nullable DrawStage stage;

    private float x;
    private float y;
    private float pixelsPerUnit;

    private boolean regionSet;
    private float regionX;
    private float regionY;
    private float regionWidth;
    private float regionHeight;

    private boolean destinationSet;
    private float destinationWidth;
    private float destinationHeight;

    private float rotation;
    private boolean flipped;

    private int tint;
    private int teamColor;
    private @Nullable PaletteTexture palette;

    private int shadowColor;
    private float shadowOffsetX;
    private float shadowOffsetY;

    /**
     * Creates a {@link SpriteDraw} instance with the defaults of {@link #reset()}.
     */
    public SpriteDraw() {
        this.textures = null;
        this.frame    = 0;
        this.material = StandardMaterials.COLOR;
        this.stage    = null;

        this.x             = 0;
        this.y             = 0;
        this.pixelsPerUnit = 1;

        this.regionSet    = false;
        this.regionX      = 0;
        this.regionY      = 0;
        this.regionWidth  = 0;
        this.regionHeight = 0;

        this.destinationSet    = false;
        this.destinationWidth  = 0;
        this.destinationHeight = 0;

        this.rotation = 0;
        this.flipped  = false;

        this.tint      = OPAQUE_WHITE;
        this.teamColor = NO_TEAM_COLOR;
        this.palette   = null;

        this.shadowColor   = DEFAULT_SHADOW_COLOR;
        this.shadowOffsetX = 0;
        this.shadowOffsetY = 0;
    }

    /**
     * Returns the textures of the sheet the frame is drawn from.
     *
     * @return the textures
     * @throws IllegalStateException if no textures are set
     */
    public @NotNull SheetTextures getTextures() {
        SheetTextures current = this.textures;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The sprite draw has no textures.");
        }

        return current;
    }

    /**
     * Sets the textures of the sheet the frame is drawn from.
     *
     * @param textures the textures
     */
    public void setTextures(@NotNull SheetTextures textures) {
        this.textures = textures;
    }

    /**
     * @return the index of the drawn frame in the sheet, {@code 0} by default
     */
    public int getFrame() {
        return this.frame;
    }

    /**
     * Sets the index of the drawn frame in the sheet.
     *
     * @param frame the frame index
     */
    public void setFrame(int frame) {
        this.frame = frame;
    }

    /**
     * @return the material the frame is drawn with, {@link StandardMaterials#COLOR} by default
     */
    public @NotNull SpriteMaterial getMaterial() {
        return this.material;
    }

    /**
     * Sets the material the frame is drawn with.
     *
     * @param material the material
     */
    public void setMaterial(@NotNull SpriteMaterial material) {
        this.material = material;
    }

    /**
     * @return the stage whose passes are drawn, or {@code null}, the default, for every pass in order
     */
    public @Nullable DrawStage findStage() {
        return this.stage;
    }

    /**
     * Sets the stage whose passes the canvas draws, for a drawer that draws every sprite of one stage before the next.
     *
     * @param stage the stage, or {@code null} for every pass in order
     */
    public void setStage(@Nullable DrawStage stage) {
        this.stage = stage;
    }

    /**
     * @return the x of the anchor in drawing coordinates
     */
    public float getX() {
        return this.x;
    }

    /**
     * @return the y of the anchor in drawing coordinates
     */
    public float getY() {
        return this.y;
    }

    /**
     * Sets the position of the anchor.
     *
     * @param x the x of the anchor in drawing coordinates
     * @param y the y of the anchor in drawing coordinates
     */
    public void setPosition(float x, float y) {
        this.x = x;
        this.y = y;
    }

    /**
     * @return the drawing units per layout unit of the sheet, {@code 1} by default
     */
    public float getPixelsPerUnit() {
        return this.pixelsPerUnit;
    }

    /**
     * Sets the drawing units per layout unit of the sheet, the scale of the quad without a destination size.
     *
     * @param pixelsPerUnit the drawing units per layout unit
     */
    public void setPixelsPerUnit(float pixelsPerUnit) {
        this.pixelsPerUnit = pixelsPerUnit;
    }

    /**
     * @return {@code true} if a source region is set, {@code false} for the whole frame
     */
    public boolean hasSourceRegion() {
        return this.regionSet;
    }

    /**
     * @return the left of the source region in layout units from the left of the frame's stored rectangle
     */
    public float getSourceX() {
        return this.regionX;
    }

    /**
     * @return the top of the source region in layout units from the top of the frame's stored rectangle
     */
    public float getSourceY() {
        return this.regionY;
    }

    /**
     * @return the width of the source region in layout units
     */
    public float getSourceWidth() {
        return this.regionWidth;
    }

    /**
     * @return the height of the source region in layout units
     */
    public float getSourceHeight() {
        return this.regionHeight;
    }

    /**
     * Sets the part of the frame that is drawn, such as a slice or a cut tile of a picture; by default the whole frame.
     *
     * @param x      the left in layout units from the left of the frame's stored rectangle
     * @param y      the top in layout units from the top of the frame's stored rectangle
     * @param width  the width in layout units
     * @param height the height in layout units
     */
    public void setSourceRegion(float x, float y, float width, float height) {
        this.regionSet    = true;
        this.regionX      = x;
        this.regionY      = y;
        this.regionWidth  = width;
        this.regionHeight = height;
    }

    /**
     * @return {@code true} if a destination size is set, {@code false} for the drawn part at the pixels per unit
     */
    public boolean hasDestinationSize() {
        return this.destinationSet;
    }

    /**
     * @return the drawn width of the drawn part in drawing coordinates, if a destination size is set
     */
    public float getDestinationWidth() {
        return this.destinationWidth;
    }

    /**
     * @return the drawn height of the drawn part in drawing coordinates, if a destination size is set
     */
    public float getDestinationHeight() {
        return this.destinationHeight;
    }

    /**
     * Sets the size the drawn part is stretched to; its offset from the anchor scales with it. By default the drawn part is drawn at the pixels
     * per unit.
     *
     * @param width  the drawn width in drawing coordinates
     * @param height the drawn height in drawing coordinates
     */
    public void setDestinationSize(float width, float height) {
        this.destinationSet    = true;
        this.destinationWidth  = width;
        this.destinationHeight = height;
    }

    /**
     * @return the clockwise rotation of the quad about the anchor in radians, {@code 0} by default
     */
    public float getRotation() {
        return this.rotation;
    }

    /**
     * Sets the clockwise rotation of the quad about the anchor.
     *
     * @param radians the rotation in radians
     */
    public void setRotation(float radians) {
        this.rotation = radians;
    }

    /**
     * @return {@code true} if the quad is mirrored about the anchor, {@code false} otherwise
     */
    public boolean isFlipped() {
        return this.flipped;
    }

    /**
     * Sets whether the quad is mirrored about the anchor, left to right, as the frame box mirrored about its own middle.
     *
     * @param flipped {@code true} to mirror the quad
     */
    public void setFlipped(boolean flipped) {
        this.flipped = flipped;
    }

    /**
     * @return the colour the body passes are multiplied with, {@link #OPAQUE_WHITE} by default
     */
    public int getTint() {
        return this.tint;
    }

    /**
     * Sets the colour the body passes are multiplied with.
     *
     * @param color the packed {@code 0xRRGGBBAA} colour
     */
    public void setTint(int color) {
        this.tint = color;
    }

    /**
     * @return the team colour a team colour pass mixes in, {@link #NO_TEAM_COLOR} by default
     */
    public int getTeamColor() {
        return this.teamColor;
    }

    /**
     * Sets the team colour a team colour pass mixes in; its alpha is ignored.
     *
     * @param color the packed {@code 0xRRGGBBAA} colour
     */
    public void setTeamColor(int color) {
        this.teamColor = color;
    }

    /**
     * @return the palette an indexed colour layer is drawn through, or {@code null} for none
     */
    public @Nullable PaletteTexture findPalette() {
        return this.palette;
    }

    /**
     * Sets the palette an indexed colour layer is drawn through; a colour layer of colours ignores it.
     *
     * @param palette the palette, or {@code null} for none
     */
    public void setPalette(@Nullable PaletteTexture palette) {
        this.palette = palette;
    }

    /**
     * @return the colour the shadow passes draw, its alpha the shadow's opacity, {@link #DEFAULT_SHADOW_COLOR} by default
     */
    public int getShadowColor() {
        return this.shadowColor;
    }

    /**
     * @return the offset of the shadow passes' quad to the right in drawing coordinates
     */
    public float getShadowOffsetX() {
        return this.shadowOffsetX;
    }

    /**
     * @return the offset of the shadow passes' quad down in drawing coordinates
     */
    public float getShadowOffsetY() {
        return this.shadowOffsetY;
    }

    /**
     * Sets the colour and the offset of the shadow passes.
     *
     * @param color   the packed {@code 0xRRGGBBAA} colour, its alpha the shadow's opacity
     * @param offsetX the offset of the shadow's quad to the right in drawing coordinates
     * @param offsetY the offset of the shadow's quad down in drawing coordinates
     */
    public void setShadow(int color, float offsetX, float offsetY) {
        this.shadowColor   = color;
        this.shadowOffsetX = offsetX;
        this.shadowOffsetY = offsetY;
    }


    /**
     * Copies every value of another draw.
     *
     * @param other the draw to copy
     */
    public void set(@NotNull SpriteDraw other) {
        this.textures = other.textures;
        this.frame    = other.frame;
        this.material = other.material;
        this.stage    = other.stage;

        this.x             = other.x;
        this.y             = other.y;
        this.pixelsPerUnit = other.pixelsPerUnit;

        this.regionSet    = other.regionSet;
        this.regionX      = other.regionX;
        this.regionY      = other.regionY;
        this.regionWidth  = other.regionWidth;
        this.regionHeight = other.regionHeight;

        this.destinationSet    = other.destinationSet;
        this.destinationWidth  = other.destinationWidth;
        this.destinationHeight = other.destinationHeight;

        this.rotation = other.rotation;
        this.flipped  = other.flipped;

        this.tint      = other.tint;
        this.teamColor = other.teamColor;
        this.palette   = other.palette;

        this.shadowColor   = other.shadowColor;
        this.shadowOffsetX = other.shadowOffsetX;
        this.shadowOffsetY = other.shadowOffsetY;
    }

    /**
     * Returns every value to its default: no textures, frame {@code 0}, {@link StandardMaterials#COLOR} for every stage, the anchor at the
     * origin at one drawing unit per layout unit, the whole frame at that scale, no rotation or mirroring, an {@link #OPAQUE_WHITE} tint,
     * {@link #NO_TEAM_COLOR}, no palette and a {@link #DEFAULT_SHADOW_COLOR} shadow without offset.
     */
    public void reset() {
        this.textures = null;
        this.frame    = 0;
        this.material = StandardMaterials.COLOR;
        this.stage    = null;

        this.x             = 0;
        this.y             = 0;
        this.pixelsPerUnit = 1;

        this.regionSet    = false;
        this.regionX      = 0;
        this.regionY      = 0;
        this.regionWidth  = 0;
        this.regionHeight = 0;

        this.destinationSet    = false;
        this.destinationWidth  = 0;
        this.destinationHeight = 0;

        this.rotation = 0;
        this.flipped  = false;

        this.tint      = OPAQUE_WHITE;
        this.teamColor = NO_TEAM_COLOR;
        this.palette   = null;

        this.shadowColor   = DEFAULT_SHADOW_COLOR;
        this.shadowOffsetX = 0;
        this.shadowOffsetY = 0;
    }
}
