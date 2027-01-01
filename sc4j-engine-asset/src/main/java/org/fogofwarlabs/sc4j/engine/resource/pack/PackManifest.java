package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Holds the parsed {@value #FILE_NAME} of a pack: the format, the content namespace, the pack path of the content definitions file and the
 * resource sections, each a map from resource ids to pack paths in file order. The package description gives the file format.
 */
public final class PackManifest {
    /**
     * The pack path of the manifest.
     */
    public static final @NotNull String FILE_NAME = "pack.json";
    /**
     * The format number this reader understands.
     */
    public static final int FORMAT = 1;

    /**
     * The field of the format number.
     */
    private static final @NotNull String FORMAT_FIELD = "format";
    /**
     * The field of the content namespace of the pack.
     */
    private static final @NotNull String NAMESPACE_FIELD = "namespace";
    /**
     * The field of the content definitions file.
     */
    private static final @NotNull String CONTENT_FIELD = "content";

    /**
     * Reads the manifest of a pack.
     *
     * @param source the pack files
     * @return the manifest
     * @throws IOException if the manifest is missing or invalid, or a section names an invalid id or path
     */
    public static @NotNull PackManifest read(@NotNull PackSource source) throws IOException {
        String location = source.getLocation() + "!" + FILE_NAME;
        JsonObjectReader manifest = JsonObjectReader.parse(source.read(FILE_NAME), location);
        int format = manifest.getInt(FORMAT_FIELD);

        if (format != FORMAT) {
            throw Exceptions.newIOException("{0}: unsupported pack format {1}; this engine reads format {2}.", location, format, FORMAT);
        }

        String namespace = manifest.findText(NAMESPACE_FIELD);
        String content = manifest.findText(CONTENT_FIELD);

        if (content != null) {
            PackSource.checkPath(content);
        }

        Map<String, Map<String, String>> sections = new LinkedHashMap<>();

        for (Object name : manifest.getNames()) {
            String field = String.valueOf(name);

            if (!field.equals(FORMAT_FIELD) && !field.equals(NAMESPACE_FIELD) && !field.equals(CONTENT_FIELD)) {
                sections.put(field, checkEntries(manifest.getTextMap(field), manifest.getLocation(field)));
            }
        }

        return new PackManifest(namespace, content, Collections.unmodifiableMap(sections));
    }

    private static @NotNull Map<@NotNull String, @NotNull String> checkEntries(@NotNull Map<@NotNull String, @NotNull String> entries,
                                                                               @NotNull String location) throws IOException {
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            try {
                ResourceKey.of(entry.getKey());
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "{0}: invalid resource id {1}.", location, entry.getKey());
            }

            PackSource.checkPath(entry.getValue());
        }

        return entries;
    }


    private final @Nullable String namespace;
    private final @Nullable String content;

    private final @NotNull Map<@NotNull String, @NotNull Map<@NotNull String, @NotNull String>> sections;

    private PackManifest(@Nullable String namespace, @Nullable String content,
                         @NotNull Map<@NotNull String, @NotNull Map<@NotNull String, @NotNull String>> sections) {
        this.namespace = namespace;
        this.content   = content;

        this.sections = sections;
    }

    /**
     * @return the content namespace of the pack, the namespace of the ids its content declares, or {@code null} if the manifest names none
     */
    public @Nullable String findNamespace() {
        return this.namespace;
    }

    /**
     * @return the pack path of the content definitions file, or {@code null} if the pack has none
     */
    public @Nullable String findContent() {
        return this.content;
    }

    /**
     * Returns the resource ids of a section.
     *
     * @param section the section name, such as {@code "spriteSheets"}
     * @return the keys in file order, empty if the manifest has no such section
     */
    public @NotNull List<@NotNull ResourceKey> getKeys(@NotNull String section) {
        Map<String, String> entries = this.sections.getOrDefault(section, Map.of());
        List<ResourceKey> keys = new ArrayList<>(entries.size());

        for (String id : entries.keySet()) {
            keys.add(ResourceKey.of(id));
        }

        return List.copyOf(keys);
    }

    /**
     * Finds the pack path of a resource.
     *
     * @param section the section name, such as {@code "spriteSheets"}
     * @param key     the resource key
     * @return the pack path, or {@code null} if the section does not list the key
     */
    public @Nullable String findPath(@NotNull String section, @NotNull ResourceKey key) {
        return this.sections.getOrDefault(section, Map.of()).get(key.getName());
    }
}
