package org.fogofwarlabs.sc4j.engine.resource;

import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the engine resource types, the resources that the engine's client reads. A provider offers any of them and may offer types of
 * its own; the engine standard pack has a loader for every one but {@link #TEXTURE_SHEET}.
 */
public final class ResourceTypes {
    /**
     * The frames of an animated picture.
     */
    public static final @NotNull ResourceType<SpriteSheet> SPRITE_SHEET = new ResourceType<>("sprite sheet", SpriteSheet.class);
    /**
     * An animated picture stored as block-compressed GPU textures.
     */
    public static final @NotNull ResourceType<TextureSheet> TEXTURE_SHEET = new ResourceType<>("texture sheet", TextureSheet.class);
    /**
     * A palette.
     */
    public static final @NotNull ResourceType<Palette> PALETTE = new ResourceType<>("palette", Palette.class);
    /**
     * The tile pictures of a tileset.
     */
    public static final @NotNull ResourceType<TileGraphics> TILE_GRAPHICS = new ResourceType<>("tile graphics", TileGraphics.class);
    /**
     * The tile pictures of each tile code of a tileset, under the key of its tile graphics.
     */
    public static final @NotNull ResourceType<TilesetLegend> TILESET_LEGEND = new ResourceType<>("tileset legend", TilesetLegend.class);
    /**
     * A still picture of the interface: a screen, an emblem, a portrait, an icon, a skin piece or a cursor.
     */
    public static final @NotNull ResourceType<Picture> PICTURE = new ResourceType<>("picture", Picture.class);
    /**
     * A sound clip.
     */
    public static final @NotNull ResourceType<SoundClip> SOUND = new ResourceType<>("sound", SoundClip.class);
    /**
     * A string table.
     */
    public static final @NotNull ResourceType<StringTable> STRING_TABLE = new ResourceType<>("string table", StringTable.class);
    /**
     * A bitmap font.
     */
    public static final @NotNull ResourceType<FontFace> FONT = new ResourceType<>("font", FontFace.class);
    /**
     * A file that the engine does not read itself, such as a dialog definition that the client reads.
     */
    public static final @NotNull ResourceType<RawFile> FILE = new ResourceType<>("file", RawFile.class);


    private ResourceTypes() {
    }
}
