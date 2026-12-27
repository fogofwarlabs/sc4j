package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Holds the readers and writers of the mod sections of the engine map format by field name ({@link JsonSectionReader} with
 * {@link JsonSectionWriter}): top-level fields of a map beyond the engine's own. A mod registers its sections on a builder and passes the result
 * to its {@link JsonMapLoader} and {@link JsonMapWriter}; a field that is neither an engine field nor a registered section is an error.
 * {@snippet :
 * JsonMapSections sections = new JsonMapSections.Builder().addSection("decorations", DecorationSection::read, DecorationSection::write)
 *                                                         .build();
 * MapModel map = new JsonMapLoader(schema, JsonTriggerTypes.STANDARD, sections).load(file);
 * new JsonMapWriter(JsonTriggerTypes.STANDARD, sections).write(map, file);
 *}
 * <p>
 * Sections are read and written in registration order, whatever their order in the file; the triggers of the map are read after them.
 */
public final class JsonMapSections {
    /**
     * The sections of a map without mod sections.
     */
    public static final @NotNull JsonMapSections STANDARD = new Builder().build();

    /**
     * Builds {@link JsonMapSections} instances.
     */
    public static final class Builder {
        private final @NotNull Map<@NotNull String, @NotNull JsonSectionReader> readers;
        private final @NotNull Map<@NotNull String, @NotNull JsonSectionWriter> writers;

        /**
         * Creates a {@link Builder} instance without sections.
         */
        public Builder() {
            this.readers = new LinkedHashMap<>();
            this.writers = new LinkedHashMap<>();
        }

        /**
         * Registers a section, replacing a section of the same name.
         *
         * @param name   the field name of the section
         * @param reader reads the section into the map being built
         * @param writer writes the section from the map
         * @return this instance for chaining
         * @throws IllegalArgumentException if the name is a field of the engine map format
         */
        public @NotNull Builder addSection(@NotNull String name, @NotNull JsonSectionReader reader, @NotNull JsonSectionWriter writer) {
            if (JsonMapLoader.isEngineField(name)) {
                throw Exceptions.newIllegalArgumentException("The field {0} of the engine map format is not a section.", name);
            }

            this.readers.put(name, reader);
            this.writers.put(name, writer);

            return this;
        }

        /**
         * Builds a {@link JsonMapSections} instance with these sections.
         *
         * @return the built {@link JsonMapSections} instance
         */
        public @NotNull JsonMapSections build() {
            return new JsonMapSections(this);
        }
    }

    private final @NotNull Map<@NotNull String, @NotNull JsonSectionReader> readers;
    private final @NotNull Map<@NotNull String, @NotNull JsonSectionWriter> writers;

    private JsonMapSections(@NotNull Builder builder) {
        this.readers = Collections.unmodifiableMap(new LinkedHashMap<>(builder.readers));
        this.writers = Collections.unmodifiableMap(new LinkedHashMap<>(builder.writers));
    }

    /**
     * @return the field names of the sections in registration order, unmodifiable
     */
    public @NotNull Set<@NotNull String> getNames() {
        return this.readers.keySet();
    }


    /**
     * Finds the reader of a section.
     *
     * @param name the field name
     * @return the reader, or {@code null} if no section has the name
     */
    public @Nullable JsonSectionReader findReader(@NotNull String name) {
        return this.readers.get(name);
    }

    /**
     * Finds the writer of a section.
     *
     * @param name the field name
     * @return the writer, or {@code null} if no section has the name
     */
    public @Nullable JsonSectionWriter findWriter(@NotNull String name) {
        return this.writers.get(name);
    }
}
