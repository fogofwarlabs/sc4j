package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.material.*;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.PaletteTexture;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpritePlacement;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws RGBA images, layers of texture arrays, sprites with the standard passes ({@link StandardPass}), solid rectangles, lines and signed
 * distance field glyphs on an OpenGL 3.3 context: the {@link DeviceCanvas} of the OpenGL device ({@link GraphicsDevice#createCanvas}). Quads
 * are batched per texture or array layer and sprite pass, its layer, palette and team colour, and submitted when they, the shader, the blend
 * mode or the clip change, before a texture of the device changes, and at {@link #end}.
 * <p>
 * The transform and the opacity apply to the vertices on the CPU and do not break a batch.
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
     * The texture units of the sampled image, of a sprite's team mask or shadow layer, and of a sprite's palette.
     */
    private static final int IMAGE_UNIT = 0;
    private static final int LAYER_UNIT = 1;
    private static final int PALETTE_UNIT = 2;

    /**
     * The sprite shader's pass kinds and team colour rules.
     */
    private static final int COLOR_PASS = 0;
    private static final int TEAM_COLOR_PASS = 1;
    private static final int SHADOW_PASS = 2;
    private static final int SILHOUETTE_PASS = 3;
    private static final int LERP_RULE = 0;
    private static final int MULTIPLY_RULE = 1;
    private static final int ADD_RULE = 2;

    /**
     * The first texture coordinate of the right and of the bottom edge in a sprite's coordinates, and the corner values of its quad.
     */
    private static final int RIGHT_COORDINATE = 2;
    private static final int BOTTOM_COORDINATE = 3;
    private static final int TOP_RIGHT_CORNER = 2;
    private static final int BOTTOM_RIGHT_CORNER = 4;
    private static final int BOTTOM_LEFT_CORNER = 6;

    /**
     * The uniform names of the shaders: the drawing coordinates' size, the sampled image, the distance-field texel size and drop shadow, and
     * the sprite's layer, palette, pass kind, team colour rule, indexing and team colour, and the drawn layer of a texture array.
     */
    private static final @NotNull String FRAMEBUFFER_SIZE_UNIFORM = "framebufferSize";
    private static final @NotNull String IMAGE_TEXTURE_UNIFORM = "imageTexture";
    private static final @NotNull String INVERSE_RESOLUTION_UNIFORM = "inverseResolution";
    private static final @NotNull String SHADOW_DATA_UNIFORM = "shadowData";
    private static final @NotNull String LAYER_TEXTURE_UNIFORM = "layerTexture";
    private static final @NotNull String PALETTE_TEXTURE_UNIFORM = "paletteTexture";
    private static final @NotNull String PASS_KIND_UNIFORM = "passKind";
    private static final @NotNull String TEAM_RULE_UNIFORM = "teamRule";
    private static final @NotNull String INDEXED_UNIFORM = "indexed";
    private static final @NotNull String TEAM_COLOR_UNIFORM = "teamColor";
    private static final @NotNull String ARRAY_LAYER_UNIFORM = "arrayLayer";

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
     * The shader of a layer of a texture array ({@link Canvas#drawTextureLayer}).
     */
    private static final @NotNull String ARRAY_FRAGMENT_SHADER = """
                                                                 #version 330 core
                                                                 in vec2 sampleCoordinates;
                                                                 in vec4 vertexColor;
                                                                 uniform sampler2DArray imageTexture;
                                                                 uniform float arrayLayer;
                                                                 out vec4 resultColor;
                                                                 void main() {
                                                                     vec4 texel = texture(imageTexture, vec3(sampleCoordinates, arrayLayer));
                                                                     resultColor = texel * vertexColor;
                                                                 }
                                                                 """;
    /**
     * The sprite shader of the standard passes ({@link Canvas#drawSprite}): the colour layer, its index read from the nearest texel and looked
     * up in the palette when indexed, in a team colour by the mask and a rule, or the shadow colour of the vertices with a coverage from the
     * shadow layer or from the colour's alpha.
     */
    private static final @NotNull String SPRITE_FRAGMENT_SHADER = """
                                                                  #version 330 core
                                                                  in vec2 sampleCoordinates;
                                                                  in vec4 vertexColor;
                                                                  uniform sampler2D imageTexture;
                                                                  uniform sampler2D layerTexture;
                                                                  uniform sampler2D paletteTexture;
                                                                  uniform int passKind;
                                                                  uniform int teamRule;
                                                                  uniform bool indexed;
                                                                  uniform vec3 teamColor;
                                                                  out vec4 resultColor;
                                                                  vec4 sampleColor() {
                                                                      if (indexed) {
                                                                          ivec2 size = textureSize(imageTexture, 0);
                                                                          ivec2 texel = ivec2(sampleCoordinates * vec2(size));
                                                                          float index = texelFetch(imageTexture, min(texel, size - 1), 0).r;
                                                                          return texelFetch(paletteTexture, ivec2(int(index * 255.0 + 0.5), 0), 0);
                                                                      }
                                                                      return texture(imageTexture, sampleCoordinates);
                                                                  }
                                                                  void main() {
                                                                      if (passKind == 2) {
                                                                          float coverage = texture(layerTexture, sampleCoordinates).r;
                                                                          resultColor = vec4(vertexColor.rgb, vertexColor.a * coverage);
                                                                          return;
                                                                      }
                                                                      vec4 color = sampleColor();
                                                                      if (passKind == 3) {
                                                                          resultColor = vec4(vertexColor.rgb, vertexColor.a * color.a);
                                                                          return;
                                                                      }
                                                                      if (passKind == 1) {
                                                                          float mask = texture(layerTexture, sampleCoordinates).r;
                                                                          if (teamRule == 2) {
                                                                              vec3 added = color.rgb * color.a + teamColor * mask;
                                                                              float alpha = color.a * vertexColor.a;
                                                                              resultColor = vec4(added * vertexColor.rgb * vertexColor.a, alpha);
                                                                              return;
                                                                          }
                                                                          vec3 target = teamRule == 1 ? color.rgb * teamColor : teamColor;
                                                                          color.rgb = mix(color.rgb, target, mask);
                                                                      }
                                                                      resultColor = color * vertexColor;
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

    /**
     * Holds a drawing state saved by {@link #save}, reused by later saves once closed.
     */
    private final class SavedState implements CanvasState {
        private final int depth;
        private final @NotNull Affine2 transform;

        private boolean open;

        private float opacity;
        private @NotNull BlendMode blendMode;

        private boolean clipped;
        private int clipLeft;
        private int clipTop;
        private int clipRight;
        private int clipBottom;

        private SavedState(int depth) {
            this.depth     = depth;
            this.transform = new Affine2();

            this.open = false;

            this.opacity   = 1;
            this.blendMode = BlendMode.ALPHA_COVERAGE;

            this.clipped    = false;
            this.clipLeft   = 0;
            this.clipTop    = 0;
            this.clipRight  = 0;
            this.clipBottom = 0;
        }

        /**
         * Restores the transform, the opacity, the blend mode and the clip of the canvas to those at the save; the states saved after this one
         * are closed with it. Closing a closed state, or a state of a drawing that ended, does nothing until a later save returns the state
         * again; closing it then closes that save.
         */
        @Override
        public void close() {
            GlCanvas.this.restore(this);
        }
    }


    private final @NotNull GlGraphicsDevice device;

    private final int program;
    private final int framebufferUniform;
    private final int imageUniform;

    private final int sdfProgram;
    private final int sdfFramebufferUniform;
    private final int sdfImageUniform;
    private final int sdfResolutionUniform;
    private final int sdfShadowUniform;

    private final int spriteProgram;
    private final int spriteFramebufferUniform;
    private final int spriteImageUniform;
    private final int spriteLayerUniform;
    private final int spritePaletteUniform;
    private final int spritePassUniform;
    private final int spriteRuleUniform;
    private final int spriteIndexedUniform;
    private final int spriteTeamColorUniform;

    private final int arrayProgram;
    private final int arrayFramebufferUniform;
    private final int arrayImageUniform;
    private final int arrayLayerUniform;

    private final int vertexArray;
    private final int vertexBuffer;
    private final @NotNull FloatBuffer vertices;

    private @Nullable GlTexture whiteTexture;
    private final @NotNull Map<@NotNull Integer, @NotNull GlTexture> defaultTextures;

    private @Nullable GlTexture batchTexture;
    private boolean batchField;
    private float batchShadowOffset;
    private float batchShadowPower;
    private @Nullable StandardPass batchPass;
    private @Nullable GlTexture batchLayer;
    private @Nullable GlTexture batchPalette;
    private int batchTeamColor;
    private @Nullable GlTextureArray batchArray;
    private int batchArrayLayer;

    private final float @NotNull [] corners;
    private final float @NotNull [] coordinates;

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

    private final @NotNull Affine2 transform;
    private boolean transformed;
    private float opacity;
    private float colorOpacity;
    private @NotNull BlendMode blendMode;

    private boolean clipped;
    private int clipLeft;
    private int clipTop;
    private int clipRight;
    private int clipBottom;

    private final @NotNull List<@NotNull SavedState> savedStates;
    private int savedCount;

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
        this.vertices        = MemoryUtil.memAllocFloat(MAXIMUM_QUADS * QUAD_FLOATS);
        this.defaultTextures = new HashMap<>();

        try {
            this.program            = GlShaderProgramUtils.linkProgram(SHADER_PROGRAM_NAME, VERTEX_SHADER, FRAGMENT_SHADER);
            this.framebufferUniform = glGetUniformLocation(this.program, FRAMEBUFFER_SIZE_UNIFORM);
            this.imageUniform       = glGetUniformLocation(this.program, IMAGE_TEXTURE_UNIFORM);

            this.sdfProgram            = GlShaderProgramUtils.linkProgram(SHADER_PROGRAM_NAME, VERTEX_SHADER, SDF_FRAGMENT_SHADER);
            this.sdfFramebufferUniform = glGetUniformLocation(this.sdfProgram, FRAMEBUFFER_SIZE_UNIFORM);
            this.sdfImageUniform       = glGetUniformLocation(this.sdfProgram, IMAGE_TEXTURE_UNIFORM);
            this.sdfResolutionUniform  = glGetUniformLocation(this.sdfProgram, INVERSE_RESOLUTION_UNIFORM);
            this.sdfShadowUniform      = glGetUniformLocation(this.sdfProgram, SHADOW_DATA_UNIFORM);

            this.spriteProgram            = GlShaderProgramUtils.linkProgram(SHADER_PROGRAM_NAME, VERTEX_SHADER, SPRITE_FRAGMENT_SHADER);
            this.spriteFramebufferUniform = glGetUniformLocation(this.spriteProgram, FRAMEBUFFER_SIZE_UNIFORM);
            this.spriteImageUniform       = glGetUniformLocation(this.spriteProgram, IMAGE_TEXTURE_UNIFORM);
            this.spriteLayerUniform       = glGetUniformLocation(this.spriteProgram, LAYER_TEXTURE_UNIFORM);
            this.spritePaletteUniform     = glGetUniformLocation(this.spriteProgram, PALETTE_TEXTURE_UNIFORM);
            this.spritePassUniform        = glGetUniformLocation(this.spriteProgram, PASS_KIND_UNIFORM);
            this.spriteRuleUniform        = glGetUniformLocation(this.spriteProgram, TEAM_RULE_UNIFORM);
            this.spriteIndexedUniform     = glGetUniformLocation(this.spriteProgram, INDEXED_UNIFORM);
            this.spriteTeamColorUniform   = glGetUniformLocation(this.spriteProgram, TEAM_COLOR_UNIFORM);

            this.arrayProgram            = GlShaderProgramUtils.linkProgram(SHADER_PROGRAM_NAME, VERTEX_SHADER, ARRAY_FRAGMENT_SHADER);
            this.arrayFramebufferUniform = glGetUniformLocation(this.arrayProgram, FRAMEBUFFER_SIZE_UNIFORM);
            this.arrayImageUniform       = glGetUniformLocation(this.arrayProgram, IMAGE_TEXTURE_UNIFORM);
            this.arrayLayerUniform       = glGetUniformLocation(this.arrayProgram, ARRAY_LAYER_UNIFORM);

            this.vertexArray  = glGenVertexArrays();
            this.vertexBuffer = glGenBuffers();

            this.whiteTexture = null;

            this.batchTexture      = null;
            this.batchField        = false;
            this.batchShadowOffset = 0;
            this.batchShadowPower  = 0;
            this.batchPass         = null;
            this.batchLayer        = null;
            this.batchPalette      = null;
            this.batchTeamColor    = 0;
            this.batchArray        = null;
            this.batchArrayLayer   = 0;

            this.corners     = new float[QuadrilateralUtils.CORNER_VALUES];
            this.coordinates = new float[SpritePlacement.COORDINATE_VALUES];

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

            this.transform    = new Affine2();
            this.transformed  = false;
            this.opacity      = 1;
            this.colorOpacity = 1;
            this.blendMode    = BlendMode.ALPHA_COVERAGE;

            this.clipped    = false;
            this.clipLeft   = 0;
            this.clipTop    = 0;
            this.clipRight  = 0;
            this.clipBottom = 0;

            this.savedStates = new ArrayList<>();
            this.savedCount  = 0;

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

            GlTexture white = device.createTexture(1, 1, TexelFormat.RGBA8, TextureSampling.PICTURE);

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
     * Returns the framebuffer pixels one drawing unit covers across in the current drawing, whatever the transform.
     *
     * @return the pixels per drawing unit across
     */
    @Override
    public float getPixelScaleX() {
        return this.clipScaleX;
    }

    /**
     * Returns the framebuffer pixels one drawing unit covers down in the current drawing, whatever the transform.
     *
     * @return the pixels per drawing unit down
     */
    @Override
    public float getPixelScaleY() {
        return this.clipScaleY;
    }

    /**
     * Returns whether the canvas draws a material's passes ({@link #drawSprite}); a canvas that does not draws the first material of the
     * material's fallbacks that it draws ({@link StandardMaterials#findDrawn}).
     *
     * @param material the material
     * @return {@code true} if every pass of the material is a standard pass, {@code false} otherwise
     */
    @Override
    public boolean supportsMaterial(@NotNull SpriteMaterial material) {
        for (MaterialPass pass : material.getPasses()) {
            if (!(pass instanceof StandardPass)) {
                return false;
            }
        }

        return true;
    }

    /**
     * @return the opacity of the following drawing, {@code 0} to {@code 1}
     */
    @Override
    public float getOpacity() {
        return this.opacity;
    }

    /**
     * @return how the following drawing combines with what is drawn below
     */
    @Override
    public @NotNull BlendMode getBlendMode() {
        return this.blendMode;
    }

    /**
     * @return the target the canvas draws into, or {@code null} when it does not draw
     */
    @Nullable GlRenderTarget findDrawingTarget() {
        return this.drawing ? this.drawingTarget : null;
    }


    /**
     * Uploads an image as an {@link TexelFormat#RGBA8} texture of the canvas's device.
     *
     * @param width    the image width in pixels
     * @param height   the image height in pixels
     * @param colors   the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha
     * @param sampling how the texture is sampled
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixels do not match the dimensions
     */
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors, @NotNull TextureSampling sampling) {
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

        GlTexture texture = this.device.createTexture(width, height, TexelFormat.RGBA8, sampling);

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
        if (!(target instanceof GlRenderTarget glTarget) || !target.isWindow() && target.findColorTarget(0) == null) {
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

        this.resetState();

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
        this.batchPass         = null;
        this.batchArray        = null;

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

        if (width < 0) {
            this.clipped = false;
            this.applyClip();

            return;
        }

        int left = x;
        int top = y;
        int right = x + width;
        int bottom = y + Math.max(0, height);

        if (this.transformed) {
            Affine2 current = this.transform;
            float firstX = current.transformX(left, top);
            float secondX = current.transformX(right, top);
            float thirdX = current.transformX(right, bottom);
            float fourthX = current.transformX(left, bottom);
            float firstY = current.transformY(left, top);
            float secondY = current.transformY(right, top);
            float thirdY = current.transformY(right, bottom);
            float fourthY = current.transformY(left, bottom);

            left   = (int) Math.floor(Math.min(Math.min(firstX, secondX), Math.min(thirdX, fourthX)));
            top    = (int) Math.floor(Math.min(Math.min(firstY, secondY), Math.min(thirdY, fourthY)));
            right  = (int) Math.ceil(Math.max(Math.max(firstX, secondX), Math.max(thirdX, fourthX)));
            bottom = (int) Math.ceil(Math.max(Math.max(firstY, secondY), Math.max(thirdY, fourthY)));
        }

        if (this.drawingClipped) {
            left   = Math.max(left, this.drawingClipLeft);
            top    = Math.max(top, this.drawingClipTop);
            right  = Math.min(right, this.drawingClipRight);
            bottom = Math.min(bottom, this.drawingClipBottom);
        }

        this.clipped    = true;
        this.clipLeft   = left;
        this.clipTop    = top;
        this.clipRight  = right;
        this.clipBottom = bottom;

        this.applyClip();
    }

    /**
     * Limits the drawing to its clip: the clip set within the drawing, else the drawing's own clip, else none.
     */
    private void applyClip() {
        if (this.clipped) {
            this.applyScissor(this.clipLeft, this.clipTop, this.clipRight, this.clipBottom);
        } else if (this.drawingClipped) {
            this.applyScissor(this.drawingClipLeft, this.drawingClipTop, this.drawingClipRight, this.drawingClipBottom);
        } else {
            glDisable(GL_SCISSOR_TEST);
        }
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

        this.blendMode    = mode;
        this.colorOpacity = takesColorWhole(mode) ? this.opacity : 1;

        GlRenderPass.applyBlendMode(mode);
    }

    private static boolean takesColorWhole(@NotNull BlendMode mode) {
        return mode.isEnabled() && mode.getSourceColor() == BlendFactor.ONE;
    }

    /**
     * Sets the opacity of the following drawing, until the drawing ends: the drawn alpha is multiplied by it, and under a blend mode that takes
     * the drawn colour channels whole ({@link BlendFactor#ONE}, as {@link BlendMode#PREMULTIPLIED}) the colour channels too.
     *
     * @param opacity the opacity, {@code 0} to {@code 1}
     * @throws IllegalArgumentException if the opacity is outside {@code 0} to {@code 1}
     */
    @Override
    public void setOpacity(float opacity) {
        if (!(opacity >= 0 && opacity <= 1)) {
            throw Exceptions.newIllegalArgumentException("Invalid opacity: {0}", opacity);
        }

        this.opacity      = opacity;
        this.colorOpacity = takesColorWhole(this.blendMode) ? opacity : 1;
    }

    /**
     * Saves the transform, the opacity, the blend mode and the clip of the current drawing; closing the returned state restores them. Ending
     * the drawing drops the saved states. A later save may return a closed or dropped state again; closing it then closes that save.
     *
     * @return the saved state
     */
    @Override
    public @NotNull CanvasState save() {
        if (this.savedCount == this.savedStates.size()) {
            this.savedStates.add(new SavedState(this.savedCount));
        }

        SavedState state = this.savedStates.get(this.savedCount);

        this.savedCount++;

        state.transform.set(this.transform);

        state.open       = true;
        state.opacity    = this.opacity;
        state.blendMode  = this.blendMode;
        state.clipped    = this.clipped;
        state.clipLeft   = this.clipLeft;
        state.clipTop    = this.clipTop;
        state.clipRight  = this.clipRight;
        state.clipBottom = this.clipBottom;

        return state;
    }

    private void restore(@NotNull SavedState state) {
        if (!state.open) {
            return;
        }

        for (int depth = state.depth; depth < this.savedCount; depth++) {
            this.savedStates.get(depth).open = false;
        }

        this.savedCount = state.depth;

        this.transform.set(state.transform);

        this.transformed = !state.transform.isIdentity();

        this.setOpacity(state.opacity);

        if (!this.blendMode.equals(state.blendMode)) {
            this.setBlendMode(state.blendMode);
        }

        if (this.clipped == state.clipped && this.clipLeft == state.clipLeft && this.clipTop == state.clipTop &&
            this.clipRight == state.clipRight && this.clipBottom == state.clipBottom) {
            return;
        }

        this.flush();

        this.clipped    = state.clipped;
        this.clipLeft   = state.clipLeft;
        this.clipTop    = state.clipTop;
        this.clipRight  = state.clipRight;
        this.clipBottom = state.clipBottom;

        this.applyClip();
    }

    /**
     * Moves the coordinates of the following drawing by an offset before the present transform.
     *
     * @param x the offset across
     * @param y the offset down
     */
    @Override
    public void translate(float x, float y) {
        this.transform.translate(x, y);

        this.transformed = !this.transform.isIdentity();
    }

    /**
     * Scales the coordinates of the following drawing about the origin before the present transform.
     *
     * @param x the factor across
     * @param y the factor down
     */
    @Override
    public void scale(float x, float y) {
        this.transform.scale(x, y);

        this.transformed = !this.transform.isIdentity();
    }

    /**
     * Rotates the coordinates of the following drawing about the origin before the present transform; a positive angle turns clockwise.
     *
     * @param radians the angle in radians
     */
    @Override
    public void rotate(float radians) {
        this.transform.rotate(radians);

        this.transformed = !this.transform.isIdentity();
    }

    /**
     * Applies a transform to the coordinates of the following drawing before the present transform ({@link Affine2#concatenate}).
     *
     * @param transform the transform, read at the call
     */
    @Override
    public void transform(@NotNull Affine2 transform) {
        this.transform.concatenate(transform);

        this.transformed = !this.transform.isIdentity();
    }

    /**
     * Sets the identity transform, full opacity, {@link BlendMode#ALPHA_COVERAGE} and no clip of the drawing's own, and drops the saved states.
     */
    private void resetState() {
        for (int depth = 0; depth < this.savedCount; depth++) {
            this.savedStates.get(depth).open = false;
        }

        this.savedCount = 0;

        this.transform.setToIdentity();

        this.transformed  = false;
        this.opacity      = 1;
        this.colorOpacity = 1;
        this.blendMode    = BlendMode.ALPHA_COVERAGE;
        this.clipped      = false;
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
     * Draws part of a layer of a texture array into a rectangle, as {@link #drawTexture} draws part of a texture. Quads of the same array and
     * layer are batched.
     *
     * @param array  the texture array, of the canvas's device
     * @param layer  the layer, from {@code 0} below the array's layer count
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the drawn width
     * @param height the drawn height
     * @param left   the left texture coordinate, {@code 0} to {@code 1}
     * @param top    the top texture coordinate
     * @param right  the right texture coordinate
     * @param bottom the bottom texture coordinate
     * @param color  the packed colour multiplied with the layer
     * @throws IllegalArgumentException  if the array belongs to another device
     * @throws IndexOutOfBoundsException if the layer is outside the array
     */
    @Override
    public void drawTextureLayer(@NotNull TextureArray array, int layer, float x, float y, float width, float height,
                                 float left, float top, float right, float bottom,
                                 int color) {
        if (!(array instanceof GlTextureArray glArray)) {
            throw Exceptions.newIllegalArgumentException("The texture array belongs to another device: {0}", array);
        }

        if (layer < 0 || layer >= glArray.getLayerCount()) {
            throw Exceptions.newIndexOutOfBoundsException("Layer {0} is outside {1} layers.", layer, glArray.getLayerCount());
        }

        if (this.batchArray != glArray || this.batchArrayLayer != layer) {
            this.flush();

            this.batchTexture    = null;
            this.batchField      = false;
            this.batchPass       = null;
            this.batchArray      = glArray;
            this.batchArrayLayer = layer;
        }

        this.appendQuad(x, y, x + width, y + height, left, top, right, bottom, color);
    }

    /**
     * Draws a frame of a sprite sheet's textures with the draw's material ({@link SpriteDraw}): the passes of the draw's stage, or every pass in
     * order without a stage, each with its blend mode, after which the canvas blends as before. A pass whose layer the textures lack samples the
     * default colour of the material's optional slot of the layer's role ({@link MaterialSlot}) and is left out for a required slot. Draws of
     * the same pass, textures and blend mode are batched; the order of the draws is kept.
     *
     * @param draw the draw, its textures of the canvas's device
     * @throws IllegalStateException    if the draw has no textures
     * @throws IllegalArgumentException if a texture belongs to another device
     */
    @Override
    public void drawSprite(@NotNull SpriteDraw draw) {
        SheetTextures textures = draw.getTextures();
        SpriteLayout layout = textures.getLayout();
        DrawStage stage = draw.findStage();
        PaletteTexture palette = draw.findPalette();

        if (!(textures.findTexture(LayerRoles.COLOR) instanceof Texture color)) {
            return;
        }

        GlTexture colorTexture = requireTexture(color);
        GlTexture paletteTexture = palette != null && colorTexture.getFormat() == TexelFormat.R8 ? requireTexture(palette.getTexture()) : null;

        SpritePlacement.place(layout, draw.getFrame(), draw, this.corners);
        SpritePlacement.placeTexture(layout, draw.getFrame(), draw, this.coordinates);

        for (MaterialPass pass : draw.getMaterial().getPasses()) {
            if (stage != null && pass.getStage() != stage || !(pass instanceof StandardPass standard)) {
                continue;
            }

            StandardPass.Kind kind = standard.getKind();
            boolean shadow = kind == StandardPass.Kind.SHADOW || kind == StandardPass.Kind.SILHOUETTE;
            GlTexture layer = null;

            if (kind == StandardPass.Kind.TEAM_COLOR || kind == StandardPass.Kind.SHADOW) {
                LayerRole role = kind == StandardPass.Kind.SHADOW ? LayerRoles.SHADOW : LayerRoles.TEAM_MASK;
                MaterialSlot slot = draw.getMaterial().findSlot(role);

                if (textures.findTexture(role) instanceof Texture layerTexture) {
                    layer = requireTexture(layerTexture);
                } else if (slot != null && !slot.isRequired()) {
                    layer = this.requireDefaultTexture(slot.getDefaultArgb());
                } else {
                    continue;
                }
            }

            int teamColor = kind == StandardPass.Kind.TEAM_COLOR ? draw.getTeamColor() : 0;

            if (this.batchTexture != colorTexture || this.batchPass != standard || this.batchLayer != layer ||
                this.batchPalette != paletteTexture || this.batchTeamColor != teamColor) {
                this.flush();

                this.batchTexture   = colorTexture;
                this.batchField     = false;
                this.batchPass      = standard;
                this.batchArray     = null;
                this.batchLayer     = layer;
                this.batchPalette   = paletteTexture;
                this.batchTeamColor = teamColor;
            }

            this.appendCorners(shadow ? draw.getShadowOffsetX() : 0, shadow ? draw.getShadowOffsetY() : 0,
                               shadow ? draw.getShadowColor() : draw.getTint(), takesColorWhole(standard.getBlendMode()) ? this.opacity : 1);
        }
    }

    /**
     * Appends the two triangles of the placed sprite quad, moved by an offset, with the placed texture coordinates; the alpha is multiplied by
     * the opacity and the colour channels by the given colour opacity.
     */
    private void appendCorners(float offsetX, float offsetY, int color, float colorOpacity) {
        if (this.vertices.remaining() < QUAD_FLOATS) {
            this.flush();
        }

        float[] quad = this.corners;
        float[] texture = this.coordinates;
        float red = (color >>> RGBA_RED_SHIFT) / CHANNEL_MAXIMUM * colorOpacity;
        float green = (color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM * colorOpacity;
        float blue = (color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM * colorOpacity;
        float alpha = (color & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.opacity;
        float left = texture[0];
        float top = texture[1];
        float right = texture[RIGHT_COORDINATE];
        float bottom = texture[BOTTOM_COORDINATE];

        this.appendVertex(quad[0] + offsetX, quad[1] + offsetY, left, top, red, green, blue, alpha);
        this.appendVertex(quad[TOP_RIGHT_CORNER] + offsetX, quad[TOP_RIGHT_CORNER + 1] + offsetY, right, top, red, green, blue, alpha);
        this.appendVertex(quad[BOTTOM_RIGHT_CORNER] + offsetX, quad[BOTTOM_RIGHT_CORNER + 1] + offsetY, right, bottom, red, green, blue, alpha);
        this.appendVertex(quad[0] + offsetX, quad[1] + offsetY, left, top, red, green, blue, alpha);
        this.appendVertex(quad[BOTTOM_RIGHT_CORNER] + offsetX, quad[BOTTOM_RIGHT_CORNER + 1] + offsetY, right, bottom, red, green, blue, alpha);
        this.appendVertex(quad[BOTTOM_LEFT_CORNER] + offsetX, quad[BOTTOM_LEFT_CORNER + 1] + offsetY, left, bottom, red, green, blue, alpha);
    }

    private static @NotNull GlTexture requireTexture(@NotNull Texture texture) {
        if (!(texture instanceof GlTexture glTexture)) {
            throw Exceptions.newIllegalArgumentException("The texture belongs to another device: {0}", texture);
        }

        return glTexture;
    }

    /**
     * Draws part of a one-byte signed distance field page ({@link TexelFormat#R8}) as a glyph filled with the colour, with an optional drop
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
            this.batchPass         = null;
            this.batchArray        = null;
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

        float red = (color >>> RGBA_RED_SHIFT) / CHANNEL_MAXIMUM * this.colorOpacity;
        float green = (color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.colorOpacity;
        float blue = (color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.colorOpacity;
        float alpha = (color & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.opacity;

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

        float red = (color >>> RGBA_RED_SHIFT) / CHANNEL_MAXIMUM * this.colorOpacity;
        float green = (color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.colorOpacity;
        float blue = (color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.colorOpacity;
        float alpha = (color & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.opacity;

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

    /**
     * Returns the shared texture of one texel of a colour that an optional material slot samples when the sheet has no layer of its role,
     * creating it at its first use.
     */
    private @NotNull GlTexture requireDefaultTexture(int argb) {
        GlTexture known = this.defaultTextures.get(argb);

        if (known != null) {
            return known;
        }

        GlTexture created = this.device.createTexture(1, 1, TexelFormat.RGBA8, TextureSampling.NEAREST);

        this.defaultTextures.put(argb, created);
        created.writeArgb(new int[]{argb});

        return created;
    }

    private void selectBatchTexture(@NotNull GlTexture texture) {
        if (this.batchTexture == texture && !this.batchField && this.batchPass == null) {
            return;
        }

        this.flush();

        this.batchTexture = texture;
        this.batchField   = false;
        this.batchPass    = null;
        this.batchArray   = null;
    }

    private void appendQuad(float left, float top, float right, float bottom,
                            float textureLeft, float textureTop, float textureRight, float textureBottom,
                            int color) {
        if (this.vertices.remaining() < QUAD_FLOATS) {
            this.flush();
        }

        float red = (color >>> RGBA_RED_SHIFT) / CHANNEL_MAXIMUM * this.colorOpacity;
        float green = (color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.colorOpacity;
        float blue = (color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.colorOpacity;
        float alpha = (color & CHANNEL_MASK) / CHANNEL_MAXIMUM * this.opacity;

        this.appendVertex(left, top, textureLeft, textureTop, red, green, blue, alpha);
        this.appendVertex(right, top, textureRight, textureTop, red, green, blue, alpha);
        this.appendVertex(right, bottom, textureRight, textureBottom, red, green, blue, alpha);
        this.appendVertex(left, top, textureLeft, textureTop, red, green, blue, alpha);
        this.appendVertex(right, bottom, textureRight, textureBottom, red, green, blue, alpha);
        this.appendVertex(left, bottom, textureLeft, textureBottom, red, green, blue, alpha);
    }

    private void appendVertex(float x, float y, float textureX, float textureY, float red, float green, float blue, float alpha) {
        if (this.transformed) {
            Affine2 current = this.transform;

            this.vertices.put(current.transformX(x, y)).put(current.transformY(x, y));
        } else {
            this.vertices.put(x).put(y);
        }

        this.vertices.put(textureX).put(textureY).put(red).put(green).put(blue).put(alpha);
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

        this.resetState();

        this.device.endCanvas(this);
    }

    /**
     * Submits the pending quads.
     */
    void flush() {
        GlTexture texture = this.batchTexture;
        GlTextureArray array = this.batchArray;
        StandardPass pass = this.batchPass;

        if (!this.drawing || this.vertices.position() == 0 || texture == null && array == null) {
            return;
        }

        this.vertices.flip();
        glActiveTexture(GL_TEXTURE0 + IMAGE_UNIT);

        if (array != null) {
            glBindTexture(GL_TEXTURE_2D_ARRAY, array.getName());
        } else {
            glBindTexture(GL_TEXTURE_2D, texture.getName());
        }

        glBindVertexArray(this.vertexArray);
        glBindBuffer(GL_ARRAY_BUFFER, this.vertexBuffer);
        glBufferSubData(GL_ARRAY_BUFFER, 0, this.vertices);

        if (array != null) {
            glUseProgram(this.arrayProgram);
            glUniform2f(this.arrayFramebufferUniform, this.framebufferWidth, this.framebufferHeight);
            glUniform1i(this.arrayImageUniform, IMAGE_UNIT);
            glUniform1f(this.arrayLayerUniform, this.batchArrayLayer);
            glDrawArrays(GL_TRIANGLES, 0, this.vertices.remaining() / VERTEX_FLOATS);
            glUseProgram(this.program);
        } else if (this.batchField) {
            // Distance-field output uses straight-alpha blending, applying its alpha weight again.
            glUseProgram(this.sdfProgram);
            glUniform2f(this.sdfFramebufferUniform, this.framebufferWidth, this.framebufferHeight);
            glUniform1i(this.sdfImageUniform, IMAGE_UNIT);
            glUniform2f(this.sdfResolutionUniform, 1f / texture.getWidth(), 1f / texture.getHeight());
            glUniform4f(this.sdfShadowUniform, this.batchShadowOffset, this.batchShadowOffset, this.batchShadowPower, 0f);
            glDrawArrays(GL_TRIANGLES, 0, this.vertices.remaining() / VERTEX_FLOATS);
            glUseProgram(this.program);
        } else if (pass != null) {
            this.drawSpriteBatch(pass);
        } else {
            glUseProgram(this.program);
            glDrawArrays(GL_TRIANGLES, 0, this.vertices.remaining() / VERTEX_FLOATS);
        }

        this.vertices.clear();
    }

    /**
     * Draws the batched sprite quads of a pass with the sprite shader and the pass's blend mode, then returns to the canvas's blend mode.
     */
    private void drawSpriteBatch(@NotNull StandardPass pass) {
        GlTexture layer = this.batchLayer;
        GlTexture palette = this.batchPalette;
        TeamColorRule rule = pass.findTeamColorRule();
        int teamColor = this.batchTeamColor;
        int kind = switch (pass.getKind()) {
            case COLOR -> COLOR_PASS;
            case TEAM_COLOR -> TEAM_COLOR_PASS;
            case SHADOW -> SHADOW_PASS;
            case SILHOUETTE -> SILHOUETTE_PASS;
        };
        int ruleValue = rule == null ? LERP_RULE : switch (rule) {
            case LERP -> LERP_RULE;
            case MULTIPLY -> MULTIPLY_RULE;
            case ADD -> ADD_RULE;
        };
        boolean blended = !pass.getBlendMode().equals(this.blendMode);

        if (layer != null) {
            glActiveTexture(GL_TEXTURE0 + LAYER_UNIT);
            glBindTexture(GL_TEXTURE_2D, layer.getName());
        }

        if (palette != null) {
            glActiveTexture(GL_TEXTURE0 + PALETTE_UNIT);
            glBindTexture(GL_TEXTURE_2D, palette.getName());
        }

        glActiveTexture(GL_TEXTURE0 + IMAGE_UNIT);
        glUseProgram(this.spriteProgram);
        glUniform2f(this.spriteFramebufferUniform, this.framebufferWidth, this.framebufferHeight);
        glUniform1i(this.spriteImageUniform, IMAGE_UNIT);
        glUniform1i(this.spriteLayerUniform, LAYER_UNIT);
        glUniform1i(this.spritePaletteUniform, PALETTE_UNIT);
        glUniform1i(this.spritePassUniform, kind);
        glUniform1i(this.spriteRuleUniform, ruleValue);
        glUniform1i(this.spriteIndexedUniform, palette != null ? 1 : 0);
        glUniform3f(this.spriteTeamColorUniform,
                    (teamColor >>> RGBA_RED_SHIFT) / CHANNEL_MAXIMUM,
                    (teamColor >>> RGBA_GREEN_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM,
                    (teamColor >>> RGBA_BLUE_SHIFT & CHANNEL_MASK) / CHANNEL_MAXIMUM);

        if (blended) {
            GlRenderPass.applyBlendMode(pass.getBlendMode());
        }

        glDrawArrays(GL_TRIANGLES, 0, this.vertices.remaining() / VERTEX_FLOATS);

        if (blended) {
            GlRenderPass.applyBlendMode(this.blendMode);
        }

        glUseProgram(this.program);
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
        List<GlTexture> defaults = List.copyOf(this.defaultTextures.values());

        this.whiteTexture = null;
        this.defaultTextures.clear();

        IgnoreException.execute(
                () -> {
                    if (white != null) {
                        white.close();
                    }
                },
                () -> {
                    for (GlTexture texture : defaults) {
                        IgnoreException.execute(
                                texture::close
                        );
                    }
                },
                () -> glDeleteBuffers(this.vertexBuffer),
                () -> glDeleteVertexArrays(this.vertexArray),
                () -> glDeleteProgram(this.arrayProgram),
                () -> glDeleteProgram(this.spriteProgram),
                () -> glDeleteProgram(this.sdfProgram),
                () -> glDeleteProgram(this.program),
                () -> MemoryUtil.memFree(this.vertices)
        );
    }
}
