package org.fogofwarlabs.sc4j.demo;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.demo.client.DemoOptions;
import org.fogofwarlabs.sc4j.demo.client.MainMenuScene;
import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.game.DemoModGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Represents the demo, a small real-time strategy game made only of the engine: its content comes from a pack of the engine standard data
 * pack format in the demo's jar, its maps are files of the engine map format, its rules are the engine default systems with declarative
 * requirements, and its replays and saved games are the engine formats. It needs no external data and declares no pre-run settings of its own
 * (the engine's settings apply), only in-game options.
 */
public final class DemoMod implements Mod {
    /**
     * The tool that prints the names of the demo's maps, one per line.
     */
    public static final @NotNull String MAPS_TOOL = "maps";

    private final @NotNull Deque<IgnoreException.@NotNull Callback> releases;

    /**
     * Creates a {@link DemoMod} instance; the mod host creates it as the manifest's entry class.
     */
    public DemoMod() {
        this.releases = new ArrayDeque<>();
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run ({@link ModRun#getContext()}).
     * <p>
     * A mod that refuses the run throws before it registers anything and releases what it opened itself.
     * <p>
     * Opens the demo's pack and reads its content and maps from the demo's class loader, then registers the rules and content of the demo's
     * games, the pack as the resource provider, the engine replay and save formats, its games for the engine's default headless tasks, its
     * in-game options, its network game task, its client (the main menu first) and the tool {@value #MAPS_TOOL}.
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     * @throws ModException if the pack or the maps cannot be read
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException {
        ClassLoader loader = DemoMod.class.getClassLoader();
        DemoContent content;
        DemoMaps maps;

        try {
            content = DemoContent.open(loader);
        } catch (IOException exception) {
            throw ModException.create(exception, "The demo pack cannot be read: {0}", exception.getMessage());
        }

        try {
            maps = DemoMaps.load(loader, content, context.createMapFolders());
        } catch (IOException exception) {
            IgnoreException.execute(
                    content::close
            );

            throw ModException.create(exception, "The demo maps cannot be read: {0}", exception.getMessage());
        }

        this.releases.push(content::close);

        GameSetupCodec setupCodec = content.createSetupCodec();

        new DemoRules(content, maps).define(registration.getGameDefinition());
        registration.registerResourceProvider(content.getPack());
        registration.registerReplayFormat(fileContext -> new EngineReplayFormat(fileContext.getIdentity(), content.getOrders().getCommands(),
                                                                                setupCodec));
        registration.registerSaveFormat(fileContext -> new EngineSaveFormat(fileContext.getIdentity(), setupCodec));
        registration.registerGames(definition -> new DemoModGames(new DemoGames(definition, content, maps), content, maps));
        registration.registerOptions(DemoOptions.SCHEMA);
        registration.registerHeadlessTask(new DemoNetworkTask(content, maps, context.getLogger()));
        registration.registerClient(client -> MainMenuScene.createFirstScene(client, content, maps));
        registration.registerTool(MAPS_TOOL, (run, arguments) -> printMaps(maps));
    }

    private static int printMaps(@NotNull DemoMaps maps) {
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
