package org.fogofwarlabs.sc4j.example;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardClientFactory;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.example.client.ExampleLookFactory;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.fogofwarlabs.sc4j.example.game.ExampleGames;
import org.fogofwarlabs.sc4j.example.map.ExampleMaps;
import org.fogofwarlabs.sc4j.example.rules.ExampleRules;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Represents the example, a small real-time strategy game made only of the engine: its content comes from a pack of the engine standard data
 * pack format in the example's jar, its maps are files of the engine map format, its rules are the engine default systems with declarative
 * requirements, its replays and saved games are the engine formats, and its client is the engine default client with the example's names,
 * keys and team colours. It needs no external data and declares no settings of its own.
 */
public final class ExampleMod implements Mod {
    /**
     * The tool that prints the names of the example's maps, one per line.
     */
    public static final @NotNull String MAPS_TOOL = "maps";

    private final @NotNull Deque<IgnoreException.@NotNull Callback> releases;

    /**
     * Creates an {@link ExampleMod} instance; the mod host creates it as the manifest's entry class.
     */
    public ExampleMod() {
        this.releases = new ArrayDeque<>();
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run.
     * <p>
     * A mod that refuses the run throws before it registers anything and releases what it opened itself.
     * <p>
     * Opens the example's pack and reads its content and maps from the example's class loader, then registers the rules and content of the
     * example's games, the pack as the resource provider, the engine replay and save formats, its games for the engine's default headless tasks
     * and client, the engine default client with the example's look and the tool {@value #MAPS_TOOL}.
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     * @throws ModException if the pack or the maps cannot be read
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException {
        ClassLoader loader = ExampleMod.class.getClassLoader();
        ExampleContent content;
        ExampleMaps maps;

        try {
            content = ExampleContent.open(loader);
        } catch (IOException exception) {
            throw ModException.create(exception, "The example pack cannot be read: {0}", exception.getMessage());
        }

        try {
            maps = ExampleMaps.load(loader, content, context.createMapFolders());
        } catch (IOException exception) {
            IgnoreException.execute(
                    content::close
            );

            throw ModException.create(exception, "The example maps cannot be read: {0}", exception.getMessage());
        }

        this.releases.push(content::close);

        GameSetupCodec setupCodec = content.createSetupCodec();

        new ExampleRules(content, maps).define(registration.getGameDefinition());
        registration.registerResourceProvider(content.getPack());
        registration.registerReplayFormat(fileContext -> new EngineReplayFormat(fileContext.getIdentity(), content.getOrders().getCommands(),
                                                                                setupCodec));
        registration.registerSaveFormat(fileContext -> new EngineSaveFormat(fileContext.getIdentity(), setupCodec));
        registration.registerGames(definition -> new ExampleGames(definition, content, maps));
        registration.registerClient(new StandardClientFactory(new ExampleLookFactory(content)));
        registration.registerTool(MAPS_TOOL, (run, arguments) -> printMaps(maps));
    }

    private static int printMaps(@NotNull ExampleMaps maps) {
        for (MapReference map : maps.getReferences()) {
            System.out.println(map.getName());
        }

        return 0;
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        while (!this.releases.isEmpty()) {
            IgnoreException.execute(
                    this.releases.pop()
            );
        }
    }
}
