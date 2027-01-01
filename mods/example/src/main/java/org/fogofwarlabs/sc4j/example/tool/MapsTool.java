package org.fogofwarlabs.sc4j.example.tool;

import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.fogofwarlabs.sc4j.example.map.ExampleMaps;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Prints the names of the example's maps, one per line.
 */
public final class MapsTool implements ModTool {
    /**
     * Creates a {@link MapsTool} instance; the mod host creates it as the class of the manifest's tool {@code maps}.
     */
    public MapsTool() {
    }

    /**
     * Runs the tool to its end. The tool closes what it opens; the mod host closes the context's work scope afterwards.
     * <p>
     * A required setting may have no value, and changed settings are not saved.
     * <p>
     * Reads the content and the maps of the example from its class loader and prints the names of the maps.
     *
     * @param context the manifest, settings, files, logger, translator, locale and arguments of the run
     * @return {@code 0}
     * @throws ModException if the content or the maps cannot be read
     */
    @Override
    public int run(@NotNull ModContext context) throws ModException {
        ClassLoader loader = MapsTool.class.getClassLoader();

        try (ExampleContent content = ExampleContent.open(loader)) {
            for (MapReference map : ExampleMaps.load(loader, content, context.createMapFolders()).getReferences()) {
                System.out.println(map.getName());
            }
        } catch (IOException exception) {
            throw ModException.create(exception, "The example maps cannot be read: {0}", exception.getMessage());
        }

        return 0;
    }
}
