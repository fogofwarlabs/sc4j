package org.fogofwarlabs.sc4j.exampleclient;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.computer.ComputerSettings;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.pack.PackContent;
import org.fogofwarlabs.sc4j.engine.pack.PackContentReader;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.rules.StandardRuleset;
import org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings;
import org.fogofwarlabs.sc4j.exampleclient.client.ExampleClientFactory;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Represents the example client mod: a tiny game of its own and a client of its own. The game has one faction ({@value #FACTION}) with a
 * worker, a hall that trains workers and fighters, and a fighter; its content is a pack in the engine standard data pack format and its one
 * map ({@link ExampleMaps}) a file of the engine map format. The rules are the engine default ruleset with computer players that attack early;
 * the replays are the engine format. The client ({@link ExampleClientFactory}) shows a title scene of its own and watches a game of two computer
 * players.
 */
public final class ExampleClientMod implements Mod {
    /**
     * The resource path of the pack root.
     */
    public static final @NotNull String PACK_ROOT = "example-client/pack";

    /**
     * The name of the only faction in the pack's namespace.
     */
    public static final @NotNull String FACTION = "settlers";
    /**
     * The name of the only resource kind in the pack's namespace.
     */
    public static final @NotNull String ORE = "ore";

    /**
     * The nominal duration of one tick, in milliseconds.
     */
    public static final int TICK_MILLISECONDS = 50;

    /**
     * The ore every player starts with.
     */
    public static final int START_ORE = 50;

    private static final int WORKER_TARGET = 6;
    private static final int PRODUCTION_BUILDING_TARGET = 1;
    private static final int FIRST_WAVE_SIZE = 4;
    private static final int WAVE_GROWTH = 2;
    private static final int MAXIMUM_WAVE_SIZE = 10;

    private final @NotNull Deque<IgnoreException.@NotNull Callback> releases;

    /**
     * Creates an {@link ExampleClientMod} instance; the mod host creates it as the manifest's entry class.
     */
    public ExampleClientMod() {
        this.releases = new ArrayDeque<>();
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine. The
     * registration is closed when this method returns; the context stays valid for the whole run ({@link ModRun#getContext()}).
     * <p>
     * A mod that refuses the run throws before it registers anything and releases what it opened itself.
     * <p>
     * Opens the pack and reads its content and the map from the mod's class loader, then registers the rules and content of the games, the
     * engine replay format, the games and the client.
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     * @throws ModException if the pack or the map cannot be read
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException {
        ClassLoader loader = ExampleClientMod.class.getClassLoader();
        PackAssets pack;

        try {
            pack = PackAssets.openResources(loader, PACK_ROOT);
        } catch (IOException exception) {
            throw ModException.create(exception, "The example pack cannot be read: {0}", exception.getMessage());
        }

        this.releases.push(pack::close);

        ContentRegistry schema = new ContentRegistry();
        PackContent content;
        ExampleMaps maps;

        try {
            content = PackContentReader.read(pack, schema);

            content.register(schema);

            maps = ExampleMaps.load(loader, schema);
        } catch (IOException exception) {
            this.close();

            throw ModException.create(exception, "The example content cannot be read: {0}", exception.getMessage());
        }

        StandardOrders orders = StandardOrders.find(schema, content.getNamespace());
        StandardCommands commands = new StandardCommands.Builder().build();
        Faction faction = content.require(Faction.KIND, ContentId.of(content.getNamespace(), FACTION));
        ResourceKind ore = content.require(ResourceKind.KIND, ContentId.of(content.getNamespace(), ORE));
        GameSetupCodec setupCodec = new GameSetupCodec(List.of(faction), List.of());

        defineGames(registration.getGameDefinition(), content, orders, commands, ore, maps);
        registration.registerReplayFormat(fileContext -> new EngineReplayFormat(fileContext.getIdentity(), commands.getRegistry(), setupCodec));
        registration.registerGames(definition -> new ExampleGames(definition, maps, commands.getRegistry(), setupCodec, faction));
        registration.registerClient(new ExampleClientFactory());
    }

    private static void defineGames(GameDefinition.@NotNull Builder builder, @NotNull PackContent content, @NotNull StandardOrders orders,
                                    @NotNull StandardCommands commands, @NotNull ResourceKind ore, @NotNull ExampleMaps maps) {
        ComputerSettings computer = new ComputerSettings.Builder(orders.getGather(), orders.getAttackMove())
                .setWorkerTarget(WORKER_TARGET)
                .setProductionBuildingTarget(PRODUCTION_BUILDING_TARGET)
                .setFirstWaveSize(FIRST_WAVE_SIZE)
                .setWaveGrowth(WAVE_GROWTH)
                .setMaximumWaveSize(MAXIMUM_WAVE_SIZE)
                .build();
        StandardRulesetSettings settings = new StandardRulesetSettings.Builder(orders)
                .setCommands(commands)
                .setRequirements(content.getRequirements())
                .setComputerSettings(computer)
                .setStartResources(ResourceCost.of(ore, START_ORE))
                .build();

        builder.setTickRate(TickRate.ofMilliseconds(TICK_MILLISECONDS))
               .setMaps(maps);

        new StandardRuleset(settings).define(builder);
        content.register(builder.getContent());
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
