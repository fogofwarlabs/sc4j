package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws RGBA images, images with a team colour mask, solid rectangles, lines and signed distance field glyphs on an OpenGL 3.3 context: the
 * {@link DeviceCanvas} of the OpenGL device ({@link GraphicsDevice#createCanvas}). Quads are batched per texture, mask and team colour and
 * submitted when the texture, the shader, the blend mode or the clip changes, before a texture of the device changes, and at {@link #end}.
 */
final class GlCanvas implements DeviceCanvas {
    /**
     * The renderer name of the shader failure messages.
     */
    private static final @NotNull String SHADER_PROGRAM_NAME = "Interface";

    /**
     * The bytes of an RGBA texel and the offsets of its channels.
     */
    private static final int RGBA_BYTES = 4;
    private static final int RGBA_GREEN = 1;
    private static final int RGBA_BLUE = 2;
    private static final int RGBA_ALPHA = 3;

    /**
     * The value of a full colour channel, as a byte and as the float a channel is divided by.
     */
    private static final byte FULL_CHANNEL = (byte) 0xFF;
    private static final float CHANNEL_MAXIMUM = 255.0f;

    /**
     * The bit shifts of the channels of a packed {@code 0xRRGGBBAA} colour.
     */
    private static final int RGBA_RED_SHIFT = 24;
    private static final int RGBA_GREEN_SHIFT = 16;
    private static final int RGBA_BLUE_SHIFT = 8;

    /**
     * The mask of one channel of a packed {@code 0xRRGGBBAA} colour.
     */
    private static final int CHANNEL_MASK = 0xFF;

    /**
     * The bit shifts of the channels of a packed {@code 0xAARRGGBB} colour.
     */
    private static final int ARGB_ALPHA_SHIFT = 24;
    private static final int ARGB_RED_SHIFT = 16;
    private static final int ARGB_GREEN_SHIFT = 8;

    /**
     * The divisor of half a line thickness.
     */
    private static final int HALF_DIVISOR = 2;

    /**
     * The vertex layout: position, texture coordinates and colour.
     */
    private static final int POSITION_ATTRIBUTE = 0;
    private static final int COORDINATES_ATTRIBUTE = 1;
    private static final int COLOR_ATTRIBUTE = 2;
    private static final int POSITION_COMPONENTS = 2;
    private static final int COORDINATES_COMPONENTS = 2;
    private static final int COLOR_COMPONENTS = 4;
    private static final int COORDINATES_OFFSET = POSITION_COMPONENTS;
    private static final int COLOR_OFFSET = COORDINATES_OFFSET + COORDINATES_COMPONENTS;
    private static final int VERTEX_FLOATS = COLOR_OFFSET + COLOR_COMPONENTS;

    /**
     * The floats of a quad's two triangles, and the quads the vertex buffer holds.
     */
    private static final int QUAD_FLOATS = GraphicsDevice.QUAD_VERTICES * VERTEX_FLOATS;
    private static final int MAXIMUM_QUADS = 4096;

    /**
     * The texture units of the sampled image and of the team colour mask.
     */
    private static final int IMAGE_UNIT = 0;
    private static final int MASK_UNIT = 1;

    /**
     * The uniform names of the shaders: the drawing coordinates' size, the sampled image, the distance-field texel size and drop shadow, and
     * the team colour mask with its colour.
     */
    private static final @NotNull String FRAMEBUFFER_SIZE_UNIFORM = "framebufferSize";
    private static final @NotNull String IMAGE_TEXTURE_UNIFORM = "imageTexture";
    private static final @NotNull String INVERSE_RESOLUTION_UNIFORM = "inverseResolution";
    private static final @NotNull String SHADOW_DATA_UNIFORM = "shadowData";
    private static final @NotNull String MASK_TEXTURE_UNIFORM = "maskTexture";
    private static final @NotNull String TEAM_COLOR_UNIFORM = "teamColor";

    private static final @NotNull String VERTEX_SHADER = """
                                                         #version 330 core
                                                         layout(location = 0) in vec2 position;
                                                         layout(location = 1) in vec2 coordinates;
                                                         layout(location = 2) in vec4 color;
                                                         uniform vec2 framebufferSize;
                                                         out vec2 sampleCoordinates;
                                                         out vec4 vertexColor;
                                                         void main() {
                                                             gl_Position = vec4(position.x * 2.0 / framebufferSize.x - 1.0,
                                                                                1.0 - position.y * 2.0 / framebufferSize.y, 0.0, 1.0);
                                                             sampleCoordinates = coordinates;
                                                             vertexColor = color;
                                                         }
                                                         """;
    private static final @NotNull String FRAGMENT_SHADER = """
                                                           #version 330 core
                                                           in vec2 sampleCoordinates;
                                                           in vec4 vertexColor;
                                                           uniform sampler2D imageTexture;
                                                           out vec4 resultColor;
                                                           void main() {
                                                               resultColor = texture(imageTexture, sampleCoordinates) * vertexColor;
                                                           }
                                                           """;
    /**
     * The team colour mask shader: the team colour weighted by the mask's red channel is added to the image's colour channels
     * ({@link Canvas#drawTexture(Texture, Texture, int, float, float, float, float, float, float, float, float, int)}).
     */
    private static final @NotNull String MASK_FRAGMENT_SHADER = """
                                                                #version 330 core
                                                                in vec2 sampleCoordinates;
                                                                in vec4 vertexColor;
                                                                uniform sampler2D imageTexture;
                                                                uniform sampler2D maskTexture;
                                                                uniform vec3 teamColor;
                                                                out vec4 resultColor;
                                                                void main() {
                                                                    vec4 image = texture(imageTexture, sampleCoordinates);
                                                                    float weight = texture(maskTexture, sampleCoordinates).r;
                                                                    resultColor = vec4(min(image.rgb + teamColor * weight, 1.0), image.a) * vertexColor;
                                                                }
                                                                """;
    /**
     * The distance-field glyph shader, including coverage smoothing and an optional drop shadow; the edge is {@link Canvas#DISTANCE_FIELD_EDGE}.
     */
    private static final @NotNull String SDF_FRAGMENT_SHADER = """
                                                               #version 330 core
                                                               in vec2 sampleCoordinates;
                                                               in vec4 vertexColor;
                                                               uniform sampler2D imageTexture;
                                                               uniform vec2 inverseResolution;
                                                               uniform vec4 shadowData;
                                                               out vec4 resultColor;
                                                               float sampleField(vec2 uv) {
                                                                   const float smoothing = 1.0 / 16.0;
                                                                   const float edge = 180.0 / 255.0;
                                                                   float distance = texture(imageTexture, uv).r;
                                                                   return smoothstep(edge - smoothing, edge + smoothing, distance);
                                                               }
                                                               void main() {
                                                                   vec4 fontColor = vertexColor * 1.10;
                                                                   float mainAlpha = sampleField(sampleCoordinates);
                                                                   float shadowAlpha = sampleField(sampleCoordinates - shadowData.xy * inverseResolution) * shadowData.z;
                                                                   shadowAlpha *= fontColor.a;
                                                                   mainAlpha *= fontColor.a;
                                                                   resultColor = vec4(fontColor.rgb * mainAlpha, shadowAlpha + mainAlpha);
                                                               }
                                                               """;

    private final @NotNull GlGraphicsDevice device;

    private final int program;
    private final int framebufferUniform;
    private final int imageUniform;

    private final int sdfProgram;
    private final int sdfFramebufferUniform;
    private final int sdfImageUniform;
    private final int sdfResolutionUniform;
    private final int sdfShadowUniform;

    private final int maskProgram;
    private final int maskFramebufferUniform;
    private final int maskImageUniform;
    private final int maskMaskUniform;
    private final int maskTeamColorUniform;

    private final int vertexArray;
    private final int vertexBuffer;
    private final @NotNull FloatBuffer vertices;

    private @Nullable GlTexture whiteTexture;

    private @Nullable GlTexture batchTexture;
    private boolean batchField;
    private float batchShadowOffset;
    private float batchShadowPower;
    private @Nullable GlTexture batchMask;
    private int batchTeamColor;

    private boolean drawing;
    private @Nullable GlRenderTarget drawingTarget;

    private int framebufferWidth;
    private int framebufferHeight;
    private float clipScaleX;
    private float clipScaleY;
    private int viewportHeight;

    private boolean drawingClipped;
    private int drawingClipLeft;
    private int drawingClipTop;
    private int drawingClipRight;
    private int drawingClipBottom;

    private boolean closed;

    /**
     * Creates a {@link GlCanvas} instance on the device's current OpenGL 3.3 context.
     *
     * @param device the device whose textures it draws
     * @throws IllegalStateException if a shader of the canvas does not compile or link
     */
    GlCanvas(@NotNull GlGraphicsDevice device) {
        this.device = device;

        // Allocated first; a failing later step releases the canvas, which frees it.
        this.vertices = MemoryUtil.memAllocFloat(MAXIMUM_QUADS * QUAD_FLOATS);

        try {
            this.program            = GlShaderProgramUtils.linkProgram(SHADER_PROGRAM_NAME, VERTEX_SHADER, FRAGMENT_SHADER);
            this.framebufferUniform = glGetUniformLocation(this.program, FRAMEBUFFER_SIZE_UNIFORM);
            this.imageUniform       = glGetUniformLocation(this.program, IMAGE_TEXTURE_UNIFORM);

            this.sdfProgram            = GlShaderProgramUtils.linkProgram(SHADER_PROGRAM_NAME, VERTEX_SHADER, SDF_FRAGMENT_SHADER);
            this.sdfFramebufferUniform = glGetUniformLocation(this.sdfProgram, FRAMEBUFFER_SIZE_UNIFORM);
            this.sdfImageUniform       = glGetUniformLocation(this.sdfProgram, IMAGE_TEXTURE_UNIFORM);
            this.sdfResolutionUniform  = glGetUniformLocation(this.sdfProgram, INVERSE_RESOLUTION_UNIFORM);
            this.sdfShadowUniform      = glGetUniformLocation(this.sdfProgram, SHADOW_DATA_UNIFORM);

            this.maskProgram            = GlShaderProgramUtils.linkProgram(SHADER_PROGRAM_NAME, VERTEX_SHADER, MASK_FRAGMENT_SHADER);
            this.maskFramebufferUniform = glGetUniformLocation(this.maskProgram, FRAMEBUFFER_SIZE_UNIFORM);
            this.maskImageUniform       = glGetUniformLocation(this.maskProgram, IMAGE_TEXTURE_UNIFORM);
            this.maskMaskUniform        = glGetUniformLocation(this.maskProgram, MASK_TEXTURE_UNIFORM);
            this.maskTeamColorUniform   = glGetUniformLocation(this.maskProgram, TEAM_COLOR_UNIFORM);

            this.vertexArray  = glGenVertexArrays();
            this.vertexBuffer = glGenBuffers();

            this.whiteTexture = null;

            this.batchTexture      = null;
            this.batchField        = false;
            this.batchShadowOffset = 0;
            this.batchShadowPower  = 0;
            this.batchMask         = null;
            this.batchTeamColor    = 0;

            this.drawing       = false;
            this.drawingTarget = null;

            this.framebufferWidth  = 0;
            this.framebufferHeight = 0;
            this.clipScaleX        = 1;
            this.clipScaleY        = 1;
            this.viewportHeight    = 0;

            this.drawingClipped    = false;
            this.drawingClipLeft   = 0;
            this.drawingClipTop    = 0;
            this.drawingClipRight  = 0;
            this.drawingClipBottom = 0;

            this.closed = false;

            glBindVertexArray(this.vertexArray);
            glBindBuffer(GL_ARRAY_BUFFER, this.vertexBuffer);
            glBufferData(GL_ARRAY_BUFFER, (long) this.vertices.capacity() * Float.BYTES, GL_STREAM_DRAW);
            glEnableVertexAttribArray(POSITION_ATTRIBUTE);
            glEnableVertexAttribArray(COORDINATES_ATTRIBUTE);
            glEnableVertexAttribArray(COLOR_ATTRIBUTE);
            glVertexAttribPointer(POSITION_ATTRIBUTE, POSITION_COMPONENTS, GL_FLOAT, false, VERTEX_FLOATS * Float.BYTES, 0L);
            glVertexAttribPointer(COORDINATES_ATTRIBUTE, COORDINATES_COMPONENTS, GL_FLOAT, false,
                                  VERTEX_FLOATS * Float.BYTES, (long) COORDINATES_OFFSET * Float.BYTES);
            glVertexAttribPointer(COLOR_ATTRIBUTE, COLOR_COMPONENTS, GL_FLOAT, false, VERTEX_FLOATS * Float.BYTES, (long) COLOR_OFFSET * Float.BYTES);
            glBindVertexArray(0);

            GlTexture white = new GlTexture(device, 1, 1, TextureFormat.RGBA8, TextureSampling.PICTURE);

            this.whiteTexture = white;
            white.writeRgba(new byte[]{FULL_CHANNEL, FULL_CHANNEL, FULL_CHANNEL, FULL_CHANNEL});
        } catch (RuntimeException exception) {
            this.release();

            throw exception;
        }
    }

    /**
     * @return the width of the drawing coordinates of the current drawing
     */
    @Override
    public int getWidth() {
        return this.framebufferWidth;
    }

    /**
     * @return the height of the drawing coordinates of the current drawing
     */
    @Override
    public int getHeight() {
        return this.framebufferHeight;
    }

    /**
     * Returns the framebuffer pixels one drawing unit covers in the current drawing.
     *
     * @return the pixels per drawing unit across
     */
    @Override
    public float getPixelScale() {
        return this.clipScaleX;
    }

    /**
     * Returns whether the canvas draws a texture with a team colour mask
     * ({@link #drawTexture(Texture, Texture, int, float, float, float, float, float, float, float, float, int)}).
     *
     * @return {@code true}; the canvas draws masks with a shader
     */
    @Override
    public boolean supportsTeamColorMask() {
        return true;
    }

    /**
     * @return the target the canvas draws into, or {@code null} when it does not draw
     */
    @Nullable GlRenderTarget getDrawingTarget() {
        return this.drawing ? this.drawingTarget : null;
    }


    /**
     * Uploads an image as an {@link TextureFormat#RGBA8} texture of the canvas's device, sampled as {@link TextureSampling#PICTURE}.
     *
     * @param width  the image width in pixels
     * @param height the image height in pixels
     * @param colors the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixels do not match the dimensions
     */
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors) {
        if (width <= 0 || height <= 0 || colors.length != width * height) {
            throw Exceptions.newIllegalArgumentException("Pixels do not match {0} by {1}.", width, height);
        }

        byte[] rgbaPixels = new byte[colors.length * RGBA_BYTES];

        for (int index = 0; index < colors.length; index++) {
            int color = colors[index];
            int offset = index * RGBA_BYTES;

            rgbaPixels[offset]              = (byte) (color >>> ARGB_RED_SHIFT);
            rgbaPixels[offset + RGBA_GREEN] = (byte) (color >>> ARGB_GREEN_SHIFT);
            rgbaPixels[offset + RGBA_BLUE]  = (byte) color;
            rgbaPixels[offset + RGBA_ALPHA] = (byte) (color >>> ARGB_ALPHA_SHIFT);
        }

        GlTexture texture = this.device.createTexture(width, height, TextureFormat.RGBA8, TextureSampling.PICTURE);

        texture.writeRgba(rgbaPixels);

        return texture;
    }


    /**
     * Begins drawing over the whole window, in window pixel coordinates.
     *
     * @param framebufferWidth  the window framebuffer width in pixels
     * @param framebufferHeight the window framebuffer height in pixels
     */
    @Override
    public void begin(int framebufferWidth, int framebufferHeight) {
        this.begin(this.device.getWindowTarget(), framebufferWidth, framebufferHeight, framebufferWidth, framebufferHeight);
    }

    /**
     * Begins drawing over the whole window as {@link #begin(int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     * <p>
     * The clip is the scissor of the drawing, set when it begins.
     *
     * @param framebufferWidth  the window framebuffer width in pixels
     * @param framebufferHeight the window framebuffer height in pixels
     * @param clipX             the left coordinate of the drawing's clip
     * @param clipY             the top coordinate of the drawing's clip
     * @param clipWidth         the width of the drawing's clip, a negative width counting as none
     * @param clipHeight        the height of the drawing's clip, a negative height counting as none
     */
    @Override
    public void begin(int framebufferWidth, int framebufferHeight, int clipX, int clipY, int clipWidth, int clipHeight) {
        this.begin(framebufferWidth, framebufferHeight);
        this.setDrawingClip(clipX, clipY, clipWidth, clipHeight);
    }

    /**
     * Begins drawing over the whole window in the logical units of an interface surface; {@link #getWidth} and {@link #getHeight} return its
     * logical size.
     * <p>
     * The surface's logical area maps onto the whole framebuffer.
     *
     * @param surface the interface surface of the frame
     */
    @Override
    public void begin(@NotNull UiSurface surface) {
        this.begin(this.device.getWindowTarget(), surface.getFramebufferWidth(), surface.getFramebufferHeight(),
                   surface.getWidth(), surface.getHeight());
    }

    /**
     * Begins drawing into colour target {@code 0} of a render target; drawing coordinates of {@code coordinateWidth} by
     * {@code coordinateHeight} map onto the whole target.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @throws IllegalArgumentException if the target is not an OpenGL target or has no colour target {@code 0}
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight) {
        if (!(target instanceof GlRenderTarget glTarget) || !target.isWindow() && target.getColorTarget(0) == null) {
            throw Exceptions.newIllegalArgumentException("The target has no color target 0 of the OpenGL device: {0}", target);
        }

        this.begin(glTarget, target.getWidth(), target.getHeight(), coordinateWidth, coordinateHeight);
    }

    /**
     * Begins drawing into a render target as {@link #begin(RenderTarget, int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     * <p>
     * The clip is the scissor of the drawing, set when it begins.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @param clipX            the left coordinate of the drawing's clip
     * @param clipY            the top coordinate of the drawing's clip
     * @param clipWidth        the width of the drawing's clip, a negative width counting as none
     * @param clipHeight       the height of the drawing's clip, a negative height counting as none
     * @throws IllegalArgumentException if the target is not an OpenGL target or has no colour target {@code 0}
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight, int clipX, int clipY, int clipWidth, int clipHeight) {
        this.begin(target, coordinateWidth, coordinateHeight);
        this.setDrawingClip(clipX, clipY, clipWidth, clipHeight);
    }

    private void begin(@NotNull GlRenderTarget target, int viewportWidth, int viewportHeight, int coordinateWidth, int coordinateHeight) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The canvas is closed.");
        }

        this.device.beginCanvas(this);

        this.drawingTarget  = target;
        this.clipScaleX     = viewportWidth / (float) coordinateWidth;
        this.clipScaleY     = viewportHeight / (float) coordinateHeight;
        this.viewportHeight = viewportHeight;
        this.drawingClipped = false;

        target.bindFirst();
        glViewport(0, 0, viewportWidth, viewportHeight);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glColorMask(true, true, true, true);
        GlRenderPass.applyBlendMode(BlendMode.ALPHA_COVERAGE);
        glUseProgram(this.program);
        glUniform2f(this.framebufferUniform, coordinateWidth, coordinateHeight);

        this.drawing           = true;
        this.framebufferWidth  = coordinateWidth;
        this.framebufferHeight = coordinateHeight;
        this.batchField        = false;
        this.batchMask         = null;

        glUniform1i(this.imageUniform, IMAGE_UNIT);
        glBindVertexArray(this.vertexArray);

        this.vertices.clear();

        this.batchTexture = null;
    }

    /**
     * Sets the clip of the current drawing to a rectangle of drawing coordinates, through the scissor; every clip set in the drawing is limited
     * to it.
     */
    private void setDrawingClip(int clipX, int clipY, int clipWidth, int clipHeight) {
        this.drawingClipped    = true;
        this.drawingClipLeft   = clipX;
        this.drawingClipTop    = clipY;
        this.drawingClipRight  = clipX + Math.max(0, clipWidth);
        this.drawingClipBottom = clipY + Math.max(0, clipHeight);

        this.applyScissor(this.drawingClipLeft, this.drawingClipTop, this.drawingClipRight, this.drawingClipBottom);
    }

    /**
     * Sets the rectangle the following drawing is limited to, or lifts the limit. Within a drawing begun with a clip of its own
     * ({@link #begin(int, int, int, int, int, int)}, {@link #begin(RenderTarget, int, int, int, int, int, int)}) the rectangle is limited to that
     * clip, and lifting the limit returns to it.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to lift the limit
     * @param height the height
     */
    @Override
    public void setClip(int x, int y, int width, int height) {
        this.flush();

        if (width < 0 && !this.drawingClipped) {
            glDisable(GL_SCISSOR_TEST);

            return;
        }

        if (width < 0) {
            this.applyScissor(this.drawingClipLeft, this.drawingClipTop, this.drawingClipRight, this.drawingClipBottom);

            return;
        }

        int left = x;
        int top = y;
        int right = x + width;
        int bottom = y + Math.max(0, height);

        if (this.drawingClipped) {
            left   = Math.max(left, this.drawingClipLeft);
            top    = Math.max(top, this.drawingClipTop);
            right  = Math.min(right, this.drawingClipRight);
            bottom = Math.min(bottom, this.drawingClipBottom);
        }

        this.applyScissor(left, top, right, bottom);
    }

    /**
     * Limits the drawing to a rectangle of drawing coordinates: the scissor over its pixels, rows counted from the bottom of the framebuffer.
     */
    private void applyScissor(int left, int top, int right, int bottom) {
        int pixelLeft = Math.round(left * this.clipScaleX);
        int pixelRight = Math.round(right * this.clipScaleX);
        int pixelTop = Math.round(top * this.clipScaleY);
        int pixelBottom = Math.round(bottom * this.clipScaleY);

        glEnable(GL_SCISSOR_TEST);
        glScissor(pixelLeft, this.viewportHeight - pixelBottom, Math.max(0, pixelRight - pixelLeft), Math.max(0, pixelBottom - pixelTop));
    }

    /**
     * Sets how the following drawing combines with what is drawn below, until the drawing ends; every drawing starts with
     * {@link BlendMode#ALPHA_COVERAGE}.
     *
     * @param mode the blend mode
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        this.flush();

        GlRenderPass.applyBlendMode(mode);
    }


    /**
     * Draws a whole texture into a rectangle.
     *
     * @param texture the texture, of the canvas's device
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
        this.drawTexture(texture, x, y, width, height, 0, 0, 1, 1, color);
    }

    /**
     * Draws part of a texture into a rectangle.
     *
     * @param texture the texture, of the canvas's device
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param left    the left texture coordinate, {@code 0} to {@code 1}
     * @param top     the top texture coordinate
     * @param right   the right texture coordinate
     * @param bottom  the bottom texture coordinate
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                            float left, float top, float right, float bottom,
                            int color) {
        this.selectBatchTexture(requireTexture(texture));
        this.appendQuad(x, y, x + width, y + height, left, top, right, bottom, color);
    }

    /**
     * Draws part of a texture with a team colour added through a mask. The mask is sampled at the texture's coordinates and its red channel,
     * {@code 0} to {@code 1}, weights the team colour: the drawn colour channels are {@code min(texture.rgb + mask.r * team.rgb, 1)}, the
     * drawn alpha is the texture's, and the result is multiplied with the colour.
     * <p>
     * The quads of one texture, mask and team colour are batched and drawn by the mask shader ({@link #MASK_FRAGMENT_SHADER}).
     *
     * @param texture   the texture, of the canvas's device
     * @param mask      the mask texture, of the canvas's device
     * @param teamColor the team colour, packed {@code 0xRRGGBB}
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the drawn width
     * @param height    the drawn height
     * @param left      the left texture coordinate, {@code 0} to {@code 1}
     * @param top       the top texture coordinate
     * @param right     the right texture coordinate
     * @param bottom    the bottom texture coordinate
     * @param color     the packed colour multiplied with the result
     */
    @Override
    public void drawTexture(@NotNull Texture texture, @NotNull Texture mask, int teamColor,
                            float x, float y, float width, float height,
                            float left, float top, float right, float bottom,
                            int color) {
        GlTexture image = requireTexture(texture);
        GlTexture maskTexture = requireTexture(mask);

        if (this.batchTexture != image || this.batchMask != maskTexture || this.batchTeamColor != teamColor) {
            this.flush();

            this.batchTexture   = image;
            this.batchField     = false;
            this.batchMask      = maskTexture;
            this.batchTeamColor = teamColor;
        }

        this.appendQuad(x, y, x + width, y + height, left, top, right, bottom, color);
    }

    private static @NotNull GlTexture requireTexture(@NotNull Texture texture) {
        if (!(texture instanceof GlTexture glTexture)) {
            throw Exceptions.newIllegalArgumentException("The texture belongs to another device: {0}", texture);
        }

        return glTexture;
    }

    /**
     * Draws part of a one-byte signed distance field page ({@link TextureFormat#R8}) as a glyph filled with the colour, with an optional drop
     * shadow. The field value {@value Canvas#DISTANCE_FIELD_EDGE} is the outline, smoothed over the texels around it.
     * <p>
     * The quads of one page and drop shadow are batched and drawn by the distance-field shader ({@link #SDF_FRAGMENT_SHADER}).
     *
     * @param page         the page texture, of the canvas's device
     * @param x            the left coordinate
     * @param y            the top coordinate
     * @param width        the drawn width
     * @param height       the drawn height
     * @param left         the left texture coordinate, {@code 0} to {@code 1}
     * @param top          the top texture coordinate
     * @param right        the right texture coordinate
     * @param bottom       the bottom texture coordinate
     * @param color        the packed glyph colour
     * @param shadowOffset the drop shadow offset in texels right and down, or {@code 0}
     * @param shadowPower  the drop shadow weight, or {@code 0} for none
     */
    @Override
    public void drawDistanceField(@NotNull Texture page,
                                  float x, float y, float width, float height,
                                  float left, float top, float right, float bottom,
                                  int color,
                                  float shadowOffset, float shadowPower) {
        GlTexture texture = requireTexture(page);

        if (this.batchTexture != texture || !this.batchField || this.batchShadowOffset != shadowOffset || this.batchShadowPower != shadowPower) {
            this.flush();

            this.batchTexture      = texture;
            this.batchField        = true;
            this.batchShadowOffset = shadowOffset;
            this.batchShadowPower  = shadowPower;
            this.batchMask         = null;
        }

        this.appendQuad(x, y, x + width, y + height, left, top, right, bottom, color);
    }

    /**
     * Fills a rectangle.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width
     * @param height the height
     * @param color  the packed colour
     */
    @Override
    public void fillRectangle(float x, float y, float width, float height, int color) {
        this.selectBatchTexture(this.requireWhiteTexture());
        this.appendQuad(x, y, x + width, y + height, 0, 0, 1, 1, color);
    }

    /**
     * Draws a rectangle outline inside the rectangle.
     *
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the width
     * @param height    the height
     * @param thickness the line thickness
     * @param color     the packed colour
     */
    @Override
    public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
        this.fillRectangle(x, y, width, thickness, color);
        this.fillRectangle(x, y + height - thickness, width, thickness, color);
        this.fillRectangle(x, y, thickness, height, color);
        this.fillRectangle(x + width - thickness, y, thickness, height, color);
    }

    /**
     * Draws a straight line of the given thickness, as a quad.
     *
     * @param sourceX      the start x
     * @param sourceY      the start y
     * @param destinationX the end x
     * @param destinationY the end y
     * @param thickness    the line thickness
     * @param color        the packed colour
     */
    @Override
    public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
        float length = (float) Math.hypot(destinationX - sourceX, destinationY - sourceY);

        if (length == 0) {
            return;
        }

        float offsetX = -(destinationY - sourceY) / length * thickness / HALF_DIVISOR;
        float offsetY = (destinationX - sourceX) / length * thickness / HALF_DIVISOR;

        this.selectBatchTexture(this.requireWhiteTexture());

        if (this.vertices.remaining() < QUAD_FLOATS) {
            this.flush();
        }

        float red = (color >>> RGBA_RED_SHIFT) / CHANNEL_MAXIMUM;
        float green = (color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM;
        float blue = (color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM;
        float alpha = (color & CHANNEL_MASK) / CHANNEL_MAXIMUM;

        this.appendVertex(sourceX + offsetX, sourceY + offsetY, 0, 0, red, green, blue, alpha);
        this.appendVertex(destinationX + offsetX, destinationY + offsetY, 1, 0, red, green, blue, alpha);
        this.appendVertex(destinationX - offsetX, destinationY - offsetY, 1, 1, red, green, blue, alpha);
        this.appendVertex(sourceX + offsetX, sourceY + offsetY, 0, 0, red, green, blue, alpha);
        this.appendVertex(destinationX - offsetX, destinationY - offsetY, 1, 1, red, green, blue, alpha);
        this.appendVertex(sourceX - offsetX, sourceY - offsetY, 0, 1, red, green, blue, alpha);
    }

    /**
     * Fills a convex quadrilateral.
     * <p>
     * An axis-aligned rectangle fills as {@link #fillRectangle}; other outlines fill as two triangles.
     *
     * @param corners the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param color   the packed colour
     * @throws IndexOutOfBoundsException if the array is shorter than {@value QuadrilateralUtils#CORNER_VALUES}
     */
    @Override
    public void fillQuadrilateral(float @NotNull [] corners, int color) {
        if (QuadrilateralUtils.isRectangle(corners)) {
            this.fillRectangle(QuadrilateralUtils.getLeft(corners), QuadrilateralUtils.getTop(corners),
                               QuadrilateralUtils.getWidth(corners), QuadrilateralUtils.getHeight(corners), color);

            return;
        }

        this.selectBatchTexture(this.requireWhiteTexture());

        if (this.vertices.remaining() < QUAD_FLOATS) {
            this.flush();
        }

        float red = (color >>> RGBA_RED_SHIFT) / CHANNEL_MAXIMUM;
        float green = (color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM;
        float blue = (color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM;
        float alpha = (color & CHANNEL_MASK) / CHANNEL_MAXIMUM;

        this.appendVertex(corners[0], corners[1], 0, 0, red, green, blue, alpha);
        this.appendVertex(corners[2], corners[3], 1, 0, red, green, blue, alpha);
        this.appendVertex(corners[4], corners[5], 1, 1, red, green, blue, alpha);
        this.appendVertex(corners[0], corners[1], 0, 0, red, green, blue, alpha);
        this.appendVertex(corners[4], corners[5], 1, 1, red, green, blue, alpha);
        this.appendVertex(corners[6], corners[7], 0, 1, red, green, blue, alpha);
    }

    private @NotNull GlTexture requireWhiteTexture() {
        GlTexture white = this.whiteTexture;

        if (white == null) {
            throw Exceptions.newIllegalStateException("The canvas is closed.");
        }

        return white;
    }

    private void selectBatchTexture(@NotNull GlTexture texture) {
        if (this.batchTexture == texture && !this.batchField && this.batchMask == null) {
            return;
        }

        this.flush();

        this.batchTexture = texture;
        this.batchField   = false;
        this.batchMask    = null;
    }

    private void appendQuad(float left, float top, float right, float bottom,
                            float textureLeft, float textureTop, float textureRight, float textureBottom,
                            int color) {
        if (this.vertices.remaining() < QUAD_FLOATS) {
            this.flush();
        }

        float red = (color >>> RGBA_RED_SHIFT) / CHANNEL_MAXIMUM;
        float green = (color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM;
        float blue = (color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM;
        float alpha = (color & CHANNEL_MASK) / CHANNEL_MAXIMUM;

        this.appendVertex(left, top, textureLeft, textureTop, red, green, blue, alpha);
        this.appendVertex(right, top, textureRight, textureTop, red, green, blue, alpha);
        this.appendVertex(right, bottom, textureRight, textureBottom, red, green, blue, alpha);
        this.appendVertex(left, top, textureLeft, textureTop, red, green, blue, alpha);
        this.appendVertex(right, bottom, textureRight, textureBottom, red, green, blue, alpha);
        this.appendVertex(left, bottom, textureLeft, textureBottom, red, green, blue, alpha);
    }

    private void appendVertex(float x, float y, float textureX, float textureY, float red, float green, float blue, float alpha) {
        this.vertices.put(x).put(y).put(textureX).put(textureY).put(red).put(green).put(blue).put(alpha);
    }


    /**
     * Submits the pending drawing.
     */
    @Override
    public void end() {
        this.flush();

        glDisable(GL_SCISSOR_TEST);
        glBindVertexArray(0);
        glUseProgram(0);

        this.drawing        = false;
        this.drawingTarget  = null;
        this.drawingClipped = false;

        this.device.endCanvas(this);
    }

    /**
     * Submits the pending quads.
     */
    void flush() {
        GlTexture texture = this.batchTexture;
        GlTexture mask = this.batchMask;

        if (!this.drawing || this.vertices.position() == 0 || texture == null) {
            return;
        }

        this.vertices.flip();
        glActiveTexture(GL_TEXTURE0 + IMAGE_UNIT);
        glBindTexture(GL_TEXTURE_2D, texture.getName());
        glBindVertexArray(this.vertexArray);
        glBindBuffer(GL_ARRAY_BUFFER, this.vertexBuffer);
        glBufferSubData(GL_ARRAY_BUFFER, 0, this.vertices);

        if (this.batchField) {
            // Distance-field output uses straight-alpha blending, applying its alpha weight again.
            glUseProgram(this.sdfProgram);
            glUniform2f(this.sdfFramebufferUniform, this.framebufferWidth, this.framebufferHeight);
            glUniform1i(this.sdfImageUniform, IMAGE_UNIT);
            glUniform2f(this.sdfResolutionUniform, 1f / texture.getWidth(), 1f / texture.getHeight());
            glUniform4f(this.sdfShadowUniform, this.batchShadowOffset, this.batchShadowOffset, this.batchShadowPower, 0f);
            glDrawArrays(GL_TRIANGLES, 0, this.vertices.remaining() / VERTEX_FLOATS);
            glUseProgram(this.program);
        } else if (mask != null) {
            int teamColor = this.batchTeamColor;

            glActiveTexture(GL_TEXTURE0 + MASK_UNIT);
            glBindTexture(GL_TEXTURE_2D, mask.getName());
            glActiveTexture(GL_TEXTURE0 + IMAGE_UNIT);
            glUseProgram(this.maskProgram);
            glUniform2f(this.maskFramebufferUniform, this.framebufferWidth, this.framebufferHeight);
            glUniform1i(this.maskImageUniform, IMAGE_UNIT);
            glUniform1i(this.maskMaskUniform, MASK_UNIT);
            glUniform3f(this.maskTeamColorUniform,
                        (teamColor >>> ARGB_RED_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM,
                        (teamColor >>> ARGB_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM,
                        (teamColor & CHANNEL_MASK) / CHANNEL_MAXIMUM);
            glDrawArrays(GL_TRIANGLES, 0, this.vertices.remaining() / VERTEX_FLOATS);
            glUseProgram(this.program);
        } else {
            glUseProgram(this.program);
            glDrawArrays(GL_TRIANGLES, 0, this.vertices.remaining() / VERTEX_FLOATS);
        }

        this.vertices.clear();
    }

    /**
     * Disposes resources: releases the GPU programs, buffers and textures and the staging memory. Closing again does nothing.
     */
    @Override
    public void close() {
        this.release();
    }

    private void release() {
        if (this.closed) {
            return;
        }

        this.closed  = true;
        this.drawing = false;

        this.device.endCanvas(this);

        GlTexture white = this.whiteTexture;

        this.whiteTexture = null;

        IgnoreException.execute(
                () -> {
                    if (white != null) {
                        white.close();
                    }
                },
                () -> glDeleteBuffers(this.vertexBuffer),
                () -> glDeleteVertexArrays(this.vertexArray),
                () -> glDeleteProgram(this.maskProgram),
                () -> glDeleteProgram(this.sdfProgram),
                () -> glDeleteProgram(this.program),
                () -> MemoryUtil.memFree(this.vertices)
        );
    }
}
