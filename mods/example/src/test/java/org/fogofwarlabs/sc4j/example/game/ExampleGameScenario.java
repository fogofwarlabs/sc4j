package org.fogofwarlabs.sc4j.example.game;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.simulation.CompositeTickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.fogofwarlabs.sc4j.example.map.ExampleMaps;
import org.fogofwarlabs.sc4j.example.rules.ExampleRules;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Plays games of the example headless without the runtime: the example's content and maps from the test class loader, its game definition from
 * {@link ExampleRules}, and games of two computer players on Crossing, optionally with more inputs and a command recorder, until the
 * annihilation triggers decide them.
 */
public final class ExampleGameScenario implements Closeable {
    /**
     * The ticks after which a game counts as undecided.
     */
    public static final int TICK_LIMIT = 60000;

    private static final @NotNull String MANIFEST = "/sc4j-mod.json";
    private static final int DIGEST_LENGTH = 32;

    /**
     * Holds what a played game ended with.
     */
    public static final class Outcome {
        private final int ticks;
        private final @NotNull List<@NotNull Long> tickHashes;

        private final @NotNull String outcomes;
        private final @NotNull Set<@NotNull String> builtTypes;

        private Outcome(int ticks, @NotNull List<@NotNull Long> tickHashes, @NotNull String outcomes, @NotNull Set<@NotNull String> builtTypes) {
            this.ticks      = ticks;
            this.tickHashes = List.copyOf(tickHashes);

            this.outcomes   = outcomes;
            this.builtTypes = Set.copyOf(builtTypes);
        }

        /**
         * @return the ticks the game ran
         */
        public int getTicks() {
            return this.ticks;
        }

        /**
         * @return the state hash after every tick
         */
        public @NotNull List<@NotNull Long> getTickHashes() {
            return this.tickHashes;
        }

        /**
         * @return the outcome of every player slot, as {@code slot=OUTCOME} separated by spaces
         */
        public @NotNull String getOutcomes() {
            return this.outcomes;
        }

        /**
         * @return the content names of the unit types that came into the game after its start
         */
        public @NotNull Set<@NotNull String> getBuiltTypes() {
            return this.builtTypes;
        }
    }

    /**
     * Creates the example's mod identity from its manifest on the test class path, with an empty content digest.
     *
     * @return the created {@link ModIdentity} instance
     * @throws IOException       if the manifest cannot be read
     * @throws ManifestException if the manifest is invalid
     */
    public static @NotNull ModIdentity createIdentity() throws IOException, ManifestException {
        byte[] manifest;

        try (InputStream input = ExampleGameScenario.class.getResourceAsStream(MANIFEST)) {
            Assertions.assertNotNull(input);

            manifest = input.readAllBytes();
        }

        return ModIdentity.create(EngineVersion.CURRENT, ModManifestReader.parse(manifest), new byte[DIGEST_LENGTH], List.of());
    }

    /**
     * Finds the first unit of a player of a type, in slot order.
     *
     * @param game   the game
     * @param owner  the player
     * @param typeId the pack id of the unit type
     * @return the unit, or {@code null} if the player has none
     */
    public static @Nullable Unit findUnit(@NotNull Game game, @NotNull Player owner, @NotNull String typeId) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            UnitType type = unit.findType();

            if (unit.findOwner() == owner && type != null && type.getId().getName().equals(typeId)) {
                return unit;
            }
        }

        return null;
    }

    private static void collectTypes(@NotNull Game game, @NotNull Set<@NotNull String> seenTypes) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            UnitType type = unit.findType();

            if (type != null) {
                seenTypes.add(type.getId().getName());
            }
        }
    }


    private final @NotNull ExampleContent content;
    private final @NotNull ExampleMaps maps;
    private final @NotNull GameDefinition definition;
    private final @NotNull ExampleGames games;

    /**
     * Creates an {@link ExampleGameScenario} instance with the example's content, maps and game definition.
     *
     * @throws IOException if the example's pack or maps cannot be read
     */
    public ExampleGameScenario() throws IOException {
        ClassLoader loader = ExampleGameScenario.class.getClassLoader();
        GameDefinition.Builder builder = new GameDefinition.Builder();

        this.content = ExampleContent.open(loader);
        this.maps    = ExampleMaps.load(loader, this.content, new MapFolders(List.of(), null));

        new ExampleRules(this.content, this.maps).define(builder);

        this.definition = builder.build();
        this.games      = new ExampleGames(this.definition, this.content, this.maps);
    }

    /**
     * @return the example's content
     */
    public @NotNull ExampleContent getContent() {
        return this.content;
    }

    /**
     * @return the example's maps
     */
    public @NotNull ExampleMaps getMaps() {
        return this.maps;
    }

    /**
     * @return the game definition of the example
     */
    public @NotNull GameDefinition getDefinition() {
        return this.definition;
    }

    /**
     * @return the example's games
     */
    public @NotNull ExampleGames getGames() {
        return this.games;
    }


    /**
     * Creates the setup of a game of two computer players on Crossing.
     *
     * @param seed the seed
     * @return the created {@link GameSetup} instance
     */
    public @NotNull GameSetup createSetup(long seed) {
        return this.games.createSetup(this.maps.requireReference(ExampleMaps.CROSSING), seed);
    }

    /**
     * Plays a game of a setup until it is decided or reaches the {@link #TICK_LIMIT}.
     *
     * @param setup the setup
     * @return what the game ended with
     */
    public @NotNull Outcome play(@NotNull GameSetup setup) {
        return this.play(this.games.createGame(setup), List.of(), null);
    }

    /**
     * Plays a created game until it is decided or reaches the {@link #TICK_LIMIT}.
     *
     * @param game     the game, created from a setup of the scenario
     * @param inputs   the inputs of the game's simulation, beside the computer players
     * @param recorder the recorder of the simulation, or {@code null}
     * @return what the game ended with
     */
    public @NotNull Outcome play(@NotNull Game game, @NotNull List<@NotNull TickInputs> inputs, @Nullable TickRecorder recorder) {
        Simulation simulation = new Simulation(game, new CompositeTickInputs(inputs));
        Set<String> startTypes = new TreeSet<>();
        Set<String> seenTypes = new TreeSet<>();
        List<Long> tickHashes = new ArrayList<>();

        collectTypes(game, startTypes);
        simulation.setRecorder(recorder);

        while (!game.getOutcome().isGameOver() && game.getClock().getGameTime() < TICK_LIMIT) {
            simulation.tick();
            tickHashes.add(simulation.computeTickHash());
            collectTypes(game, seenTypes);
        }

        seenTypes.removeAll(startTypes);

        return new Outcome(game.getClock().getGameTime(), tickHashes, describeOutcomes(game), seenTypes);
    }

    /**
     * Plays a replay back with the player of its playback ({@link GamePlayback#createPlayer}) in a game of the example, until the replay's end,
     * and fails if the playback misses a state hash checkpoint of the replay.
     *
     * @param playback the playback of the replay, read through its format
     * @return what the replayed game ended with
     * @throws IOException if the replay's start does not restore
     */
    public @NotNull Outcome playBack(@NotNull GamePlayback playback) throws IOException {
        ReplayPlayer player = playback.createPlayer(this.games::createGame, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
        Simulation simulation = player.getSimulation();
        Game game = simulation.getGame();
        List<Long> tickHashes = new ArrayList<>();

        while (player.runTick()) {
            tickHashes.add(simulation.computeTickHash());
        }

        Assertions.assertEquals(0, player.getMismatchCount(), "the playback reaches every checkpoint of the recording");

        return new Outcome(game.getClock().getGameTime(), tickHashes, describeOutcomes(game), Set.of());
    }

    private static @NotNull String describeOutcomes(@NotNull Game game) {
        StringBuilder outcomes = new StringBuilder();

        for (int index = 0; index < game.getPlayerCount(); index++) {
            if (!outcomes.isEmpty()) {
                outcomes.append(' ');
            }

            outcomes.append(index).append('=').append(game.getOutcome().getOutcome(game.getPlayer(index)));
        }

        return outcomes.toString();
    }

    /**
     * Closes the example's pack.
     *
     * @throws IOException if the pack cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.content.close();
    }
}
