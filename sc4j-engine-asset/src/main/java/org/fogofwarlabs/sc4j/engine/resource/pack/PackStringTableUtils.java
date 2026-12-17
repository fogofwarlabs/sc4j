package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads a string table file of a pack, a JSON array of strings, into a {@link StringTable}.
 */
final class PackStringTableUtils {
    /**
     * Reads a string table.
     *
     * @param source the pack files
     * @param path   the pack path of the string table file
     * @return the string table
     * @throws IOException if the file cannot be read or is not an array of strings
     */
    static @NotNull StringTable read(@NotNull ResourceFiles source, @NotNull String path) throws IOException {
        List<?> entries = JsonObjectReader.parseArray(source.read(path), path);
        List<String> strings = new ArrayList<>(entries.size());

        for (int index = 0; index < entries.size(); index++) {
            strings.add(JsonObjectReader.toText(entries.get(index), path + "[" + index + "]"));
        }

        return new StringTable(strings);
    }


    private PackStringTableUtils() {
    }
}
