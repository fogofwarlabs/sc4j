package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.resource.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Provides the resources of an engine standard data pack, a folder, a zip archive or the resources of a class loader: each resource type
 * the pack offers reads the resources listed in one section of the manifest with its loader. The package description gives the file format.
 * <p>
 * An opened pack offers every engine type ({@link ResourceTypes}) but texture sheets, in the sections {@value #SPRITE_SHEETS}, {@value #PALETTES},
 * {@value #TILESETS} (tile graphics and tileset legends), {@value #PICTURES}, {@value #SOUNDS}, {@value #STRING_TABLES}, {@value #FONTS} and
 * {@value #FILES}; a mod adds the types of its own formats with {@link #addType}. The pack reads its manifest when it is opened and every
 * other file when a resource is loaded; it keeps nothing.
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
     * Opens a pack folder or zip archive.
     *
     * @param path the pack folder or zip archive
     * @return the opened pack; the caller closes it
     * @throws IOException if the pack cannot be opened or its manifest is invalid
     */
    public static @NotNull PackAssets open(@NotNull Path path) throws IOException {
        return open(PackSource.open(path));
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

    private PackAssets(@NotNull PackSource source, @NotNull PackManifest manifest) {
        this.source   = source;
        this.manifest = manifest;

        this.types = new HashMap<>();

        this.addType(ResourceTypes.SPRITE_SHEET, SPRITE_SHEETS, PackSpriteSheetUtils::read);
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
     */
    public <T> void addType(@NotNull ResourceType<T> type, @NotNull String section, @NotNull ResourceLoader<T> loader) {
        if (this.types.putIfAbsent(type, new TypeEntry<>(section, loader)) != null) {
            throw Exceptions.newIllegalArgumentException("The pack already offers the resource type {0}.", type);
        }
    }

    /**
     * Returns the keys of the resources of a type.
     *
     * @param type the resource type
     * @return the keys in manifest order, empty if the pack does not offer the type
     */
    public @NotNull List<@NotNull ResourceKey> getKeys(@NotNull ResourceType<?> type) {
        TypeEntry<?> entry = this.types.get(type);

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
        TypeEntry<?> entry = this.types.get(type);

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
        TypeEntry<?> entry = this.types.get(type);
        String path = entry != null ? this.manifest.findPath(entry.section, key) : null;

        if (entry == null || path == null) {
            throw ResourceNotFoundException.create(type, key);
        }

        return type.cast(entry.loader.load(this.source, path));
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
