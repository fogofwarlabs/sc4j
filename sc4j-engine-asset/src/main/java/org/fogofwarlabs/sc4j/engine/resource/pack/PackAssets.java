package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.resource.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Provides the resources of an engine standard data pack, a folder, a zip archive or the resources of a class loader: each resource type
 * the pack offers reads the resources listed in one section of the manifest with its loader. The package description gives the file format.
 * <p>
 * An opened pack offers every engine type ({@link ResourceTypes}), in the sections {@value #SPRITE_SHEETS}, {@value #PALETTES},
 * {@value #TILESETS} (tile graphics and tileset legends), {@value #PICTURES}, {@value #SOUNDS}, {@value #STRING_TABLES}, {@value #FONTS} and
 * {@value #FILES}; a mod adds the types of its own formats with {@link #addType}. The pack reads its manifest when it is opened and every
 * other file when a resource is loaded; it keeps nothing.
 * <p>
 * The layers of a sprite sheet name their roles by name: the pack knows the engine standard roles ({@link LayerRoles}) and a mod adds its
 * own with {@link #addLayerRole}.
 * <p>
 * A mod adds its types and roles right after opening the pack, before the first read ({@link #load}, {@link #contains}, {@link #getKeys},
 * {@link #findPath}); from then on the pack is read on any number of threads at once.
 */
public final class PackAssets implements ResourceProvider, Closeable {
    /**
     * The manifest section of the sprite sheets.
     */
    public static final @NotNull String SPRITE_SHEETS = "spriteSheets";
    /**
     * The manifest section of the palettes.
     */
    public static final @NotNull String PALETTES = "palettes";
    /**
     * The manifest section of the tilesets: their tile graphics and their legends.
     */
    public static final @NotNull String TILESETS = "tilesets";
    /**
     * The manifest section of the pictures.
     */
    public static final @NotNull String PICTURES = "pictures";
    /**
     * The manifest section of the sounds.
     */
    public static final @NotNull String SOUNDS = "sounds";
    /**
     * The manifest section of the string tables.
     */
    public static final @NotNull String STRING_TABLES = "stringTables";
    /**
     * The manifest section of the fonts.
     */
    public static final @NotNull String FONTS = "fonts";
    /**
     * The manifest section of the raw files.
     */
    public static final @NotNull String FILES = "files";

    /**
     * Holds the manifest section and the loader of one resource type of the pack.
     *
     * @param <T> the model type
     */
    private static final class TypeEntry<T> {
        private final @NotNull String section;
        private final @NotNull ResourceLoader<T> loader;

        private TypeEntry(@NotNull String section, @NotNull ResourceLoader<T> loader) {
            this.section = section;
            this.loader  = loader;
        }
    }

    /**
     * Opens a pack folder.
     *
     * @param folder the pack folder
     * @return the opened pack; the caller closes it
     * @throws IOException if the manifest is missing or invalid
     */
    public static @NotNull PackAssets open(@NotNull LocalFolder folder) throws IOException {
        return open(PackSource.open(folder));
    }

    /**
     * Opens a pack in a zip archive.
     *
     * @param archive the zip archive, whose root is the pack root
     * @return the opened pack; the caller closes it
     * @throws IOException if the archive cannot be opened or its manifest is missing or invalid
     */
    public static @NotNull PackAssets open(@NotNull LocalFile archive) throws IOException {
        return open(PackSource.open(archive));
    }

    /**
     * Opens a pack over its files and reads its manifest; the source is closed if the manifest cannot be read.
     *
     * @param source the pack files, which the pack closes
     * @return the opened pack; the caller closes it
     * @throws IOException if the manifest is missing or invalid
     */
    public static @NotNull PackAssets open(@NotNull PackSource source) throws IOException {
        try {
            return new PackAssets(source, PackManifest.read(source));
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    source::close
            );

            throw exception;
        }
    }

    /**
     * Opens a pack in the resources of a class loader, such as a pack a mod ships in its own jar.
     *
     * @param loader the class loader whose resources hold the pack, for a mod the class loader of its classes
     * @param root   the resource path of the pack root, without leading or trailing {@code /}
     * @return the opened pack; the caller closes it
     * @throws IOException if the root is invalid, or the manifest is missing or invalid
     */
    public static @NotNull PackAssets openResources(@NotNull ClassLoader loader, @NotNull String root) throws IOException {
        return open(PackSource.openResources(loader, root));
    }


    private final @NotNull PackSource source;
    private final @NotNull PackManifest manifest;

    private final @NotNull Map<@NotNull ResourceType<?>, @NotNull TypeEntry<?>> types;
    private final @NotNull Map<@NotNull String, @NotNull LayerRole> layerRoles;

    private volatile boolean read;

    private PackAssets(@NotNull PackSource source, @NotNull PackManifest manifest) {
        this.source   = source;
        this.manifest = manifest;

        this.types      = new ConcurrentHashMap<>();
        this.layerRoles = new ConcurrentHashMap<>();

        this.read = false;

        this.addLayerRole(LayerRoles.COLOR);
        this.addLayerRole(LayerRoles.TEAM_MASK);
        this.addLayerRole(LayerRoles.SHADOW);

        this.addType(ResourceTypes.SPRITE_SHEET, SPRITE_SHEETS, (files, path) -> PackSpriteSheetUtils.read(files, path, this.layerRoles));
        this.addType(ResourceTypes.PALETTE, PALETTES, PackPaletteUtils::read);
        this.addType(ResourceTypes.TILE_GRAPHICS, TILESETS, PackTilesetUtils::readGraphics);
        this.addType(ResourceTypes.TILESET_LEGEND, TILESETS, PackTilesetUtils::readLegend);
        this.addType(ResourceTypes.PICTURE, PICTURES, PackPictureUtils::read);
        this.addType(ResourceTypes.SOUND, SOUNDS, PackSoundUtils::read);
        this.addType(ResourceTypes.STRING_TABLE, STRING_TABLES, PackStringTableUtils::read);
        this.addType(ResourceTypes.FONT, FONTS, PackFontUtils::read);
        this.addType(ResourceTypes.FILE, FILES, (files, path) -> RawFile.ofOwnedContents(files.getLocation() + "!" + path, files.read(path)));
    }

    /**
     * @return the files of the pack
     */
    public @NotNull PackSource getSource() {
        return this.source;
    }

    /**
     * @return the manifest of the pack
     */
    public @NotNull PackManifest getManifest() {
        return this.manifest;
    }


    /**
     * Adds a resource type that the pack offers: the resources listed in a section of the manifest, read by a loader. Several types may read
     * one section, such as the tile graphics and the legends of the tilesets.
     *
     * @param <T>     the model type
     * @param type    the resource type
     * @param section the name of the manifest section that lists the resources of the type
     * @param loader  the loader of the resources, which receives the pack files and the pack path of each resource
     * @throws IllegalArgumentException if the pack already offers the type
     * @throws IllegalStateException    if the pack was read already
     */
    public <T> void addType(@NotNull ResourceType<T> type, @NotNull String section, @NotNull ResourceLoader<T> loader) {
        this.requireUnread();

        if (this.types.putIfAbsent(type, new TypeEntry<>(section, loader)) != null) {
            throw Exceptions.newIllegalArgumentException("The pack already offers the resource type {0}.", type);
        }
    }

    /**
     * Adds a layer role that the layers of the pack's sprite sheets may name, by its name ({@link LayerRole#getName}). A layer of a scalar role
     * ({@link RoleKind#SCALAR}) that names no {@code "channel"} reads the red channel of its picture, whatever the role.
     *
     * @param role the role
     * @throws IllegalArgumentException if the pack already knows another role of the role's name
     * @throws IllegalStateException    if the pack was read already
     */
    public void addLayerRole(@NotNull LayerRole role) {
        this.requireUnread();

        LayerRole known = this.layerRoles.putIfAbsent(role.getName(), role);

        if (known != null && known != role) {
            throw Exceptions.newIllegalArgumentException("The pack already knows a layer role named {0}.", role.getName());
        }
    }

    /**
     * Returns the keys of the resources of a type.
     *
     * @param type the resource type
     * @return the keys in manifest order, empty if the pack does not offer the type
     */
    public @NotNull List<@NotNull ResourceKey> getKeys(@NotNull ResourceType<?> type) {
        TypeEntry<?> entry = this.findType(type);

        return entry != null ? this.manifest.getKeys(entry.section) : List.of();
    }

    /**
     * Finds the pack path of a resource.
     *
     * @param type the resource type
     * @param key  the resource key
     * @return the pack path, or {@code null} if the pack does not offer the type or has no resource of it under the key
     */
    public @Nullable String findPath(@NotNull ResourceType<?> type, @NotNull ResourceKey key) {
        TypeEntry<?> entry = this.findType(type);

        return entry != null ? this.manifest.findPath(entry.section, key) : null;
    }

    /**
     * Tells whether the pack has a resource, from its manifest and without reading the resource.
     *
     * @param type the resource type
     * @param key  the key of the resource
     * @return {@code true} if the pack offers the type and lists a resource of it under the key, {@code false} otherwise
     */
    @Override
    public boolean contains(@NotNull ResourceType<?> type, @NotNull ResourceKey key) {
        return this.findPath(type, key) != null;
    }

    /**
     * Loads a resource.
     *
     * @param <T>  the model type
     * @param type the resource type
     * @param key  the key of the resource
     * @return the resource
     * @throws ResourceNotFoundException if the provider has no resource of the type under the key, or does not offer the type
     * @throws IOException               if the resource cannot be read
     */
    @Override
    public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
        TypeEntry<?> entry = this.findType(type);
        String path = entry != null ? this.manifest.findPath(entry.section, key) : null;

        if (entry == null || path == null) {
            throw ResourceNotFoundException.create(type, key);
        }

        return type.cast(entry.loader.load(this.source, path));
    }

    private @Nullable TypeEntry<?> findType(@NotNull ResourceType<?> type) {
        this.read = true;

        return this.types.get(type);
    }

    private void requireUnread() {
        if (this.read) {
            throw Exceptions.newIllegalStateException("The pack was read already; add types and layer roles before the first read.");
        }
    }


    /**
     * Closes the pack; a zip archive is closed, and later loads fail.
     *
     * @throws IOException if the archive cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.source.close();
    }
}
