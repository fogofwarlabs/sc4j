package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.List;

/**
 * Records and replays engine-only skirmish games through the engine replay format: a local client session of the skirmish map whose person
 * orders the scout a few times while the two computer players play, recorded by the game's simulation, and replay sessions whose replay
 * player plays the recordings back.
 */
public final class ReplayGameScenario {
    /**
     * The seed of the recorded games.
     */
    public static final long SEED = 0x5C4A_2026_1107L;
    /**
     * The ticks between two state hash checkpoints of the recordings.
     */
    public static final int CHECKPOINT_INTERVAL = 100;
    /**
     * The slot of the person's scout.
     */
    public static final int SCOUT_SLOT = 3;
    /**
     * The ticks at which the person orders the scout.
     */
    public static final int @NotNull [] ORDER_TICKS = {40, 300, 301, 650};

    private static final int COMMAND_ID = 0;
    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "duel";
    private static final int @NotNull [] TEAM_COLORS = {0x2050E0, 0xE03020, 0xA0A0A0, 0x20C0C0};
    private static final int @NotNull [] TARGETS = {600, 140, 200, 420, 420, 120, 120, 420};

    /**
     * Creates a {@link SessionIdentity} instance of a run of the duel mod.
     *
     * @param version the mod version
     * @param content the first byte of the content digest
     * @return the created {@link SessionIdentity} instance
     */
    public static @NotNull SessionIdentity createIdentity(@NotNull String version, int content) {
        byte[] digest = new byte[DIGEST_LENGTH];

        digest[0] = (byte) content;

        return SessionIdentity.of(ENGINE_VERSION, MOD_ID, SemanticVersion.parse(version), digest, new byte[DIGEST_LENGTH]);
    }

    private static @Nullable Unit findUnit(@NotNull Game game, @NotNull Player owner) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == owner) {
                return unit;
            }
        }

        return null;
    }


    private final @NotNull SkirmishScenario scenario;
    private final byte @NotNull [] mapContents;
    private final @NotNull MapModel map;

    private final @NotNull IssueOrderCommandType orders;
    private final @NotNull CommandRegistry<CommandType<?>> commands;
    private final @NotNull GameSetupCodec setupCodec;

    /**
     * Creates a {@link ReplayGameScenario} instance with the skirmish content, its map and its scout order command.
     *
     * @throws IOException if the map cannot be read
     */
    public ReplayGameScenario() throws IOException {
        this.scenario    = new SkirmishScenario();
        this.mapContents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        this.map         = new JsonMapLoader(this.scenario.createSchema()).read(this.mapContents, MapTestResources.TWIN_ROCKS);

        this.orders     = new IssueOrderCommandType(COMMAND_ID);
        this.commands   = new CommandRegistry<>(1);
        this.setupCodec = new GameSetupCodec(List.of(this.scenario.getWardens(), this.scenario.getRaiders()), List.of());

        this.commands.register(this.orders);
        this.commands.freeze();
    }

    /**
     * @return the command types of the games by id
     */
    public @NotNull CommandRegistry<CommandType<?>> getCommands() {
        return this.commands;
    }

    /**
     * @return the codec of the games' setups
     */
    public @NotNull GameSetupCodec getSetupCodec() {
        return this.setupCodec;
    }


    /**
     * Creates a {@link EngineReplayFormat} instance of a run of the duel mod.
     *
     * @param identity the identity of the run
     * @return the created {@link EngineReplayFormat} instance
     */
    public @NotNull EngineReplayFormat createFormat(@NotNull SessionIdentity identity) {
        return new EngineReplayFormat(identity, this.commands, this.setupCodec);
    }

    /**
     * Creates a {@link GameSetup} instance of the skirmish game: two computer players, a neutral player and the scout's person.
     *
     * @param seed the seed
     * @return the created {@link GameSetup} instance
     */
    public @NotNull GameSetup createSetup(long seed) {
        String name = this.map.getName();

        return new GameSetup.Builder(new MapReference(name, this.mapContents))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .addPlayer(new PlayerSlot(SCOUT_SLOT, ControllerKind.HUMAN, 0, SCOUT_SLOT, null))
                .setSeed(seed)
                .build();
    }

    /**
     * Creates a {@link Game} instance of the skirmish game of a setup with the map's units placed.
     *
     * @param setup the setup
     * @return the created {@link Game} instance
     */
    public @NotNull Game createGame(@NotNull GameSetup setup) {
        return Game.create(this.scenario.createDefinition(this.map).build(), setup);
    }

    /**
     * Plays a local game of the skirmish setup with the {@link #SEED} and records it ({@link #record(EngineReplayFormat, Game, int, List)}).
     *
     * @param format     the replay format
     * @param tickCount  the ticks to play
     * @param tickHashes receives the state hash after every tick
     * @return the recorded replay
     */
    public @NotNull EngineReplay record(@NotNull EngineReplayFormat format, int tickCount, @NotNull List<@NotNull Long> tickHashes) {
        return this.record(format, this.createGame(this.createSetup(SEED)), tickCount, tickHashes);
    }

    /**
     * Plays a local game of the skirmish setup from its tick on and records it: the person orders the scout through the session's command
     * sink at the {@link #ORDER_TICKS} from the game's tick on, and the recorder of the game's simulation records every command.
     *
     * @param format     the replay format
     * @param game       the game, new or resumed from a saved game
     * @param endTick    the tick to play to
     * @param tickHashes receives the state hash after every tick
     * @return the recorded replay
     */
    public @NotNull EngineReplay record(@NotNull EngineReplayFormat format, @NotNull Game game, int endTick, @NotNull List<@NotNull Long> tickHashes) {
        Player person = game.getPlayer(SCOUT_SLOT);
        GameSession session = SessionFactory.createLocal(game, this.getCommands(), person);
        ReplayRecorder recorder = format.createRecorder(game, CHECKPOINT_INTERVAL);
        CommandSink sink = session.getCommandSink();
        int order = 0;

        Assertions.assertNotNull(sink);

        session.getSimulation().setRecorder(recorder);

        while (order < ORDER_TICKS.length && ORDER_TICKS[order] < game.getClock().getTick()) {
            order++;
        }

        for (int tick = game.getClock().getTick(); tick < endTick; tick++) {
            Unit scout = findUnit(game, person);

            if (order < ORDER_TICKS.length && ORDER_TICKS[order] == tick && scout != null) {
                sink.submit(person, this.orders, this.orders.create(game, scout, order % 2 == 0 ? this.scenario.getPatrol() : this.scenario.getMove(),
                                                                    OrderTarget.ofPoint(TARGETS[order * 2], TARGETS[order * 2 + 1]), order == 2));
                order++;
            }

            Assertions.assertTrue(session.runTick());
            tickHashes.add(game.computeStateHash());
        }

        return recorder.createReplay();
    }

    /**
     * Plays a replay back in the replay session of a game, brought to the replay's start, until the replay's end tick.
     *
     * @param replay     the replay
     * @param game       the game, created from the replay's setup or, to test a mismatch, from another one
     * @param listener   the receiver of the checkpoint mismatches, or {@code null}
     * @param tickHashes receives the state hash after every tick
     * @return the inputs that played the replay back
     * @throws IOException if the replay's start snapshot does not restore
     */
    public @NotNull ReplayInputs play(@NotNull EngineReplay replay, @NotNull Game game, @Nullable CheckpointMismatchListener listener,
                                      @NotNull List<@NotNull Long> tickHashes) throws IOException {
        replay.restoreStart(game);

        ReplayInputs inputs = replay.createInputs(listener);
        ReplayPlayer player = new ReplayPlayer(game, inputs, replay.getEndTick());
        GameSession session = SessionFactory.createReplay(player, this.getCommands());

        while (session.runTick()) {
            tickHashes.add(game.computeStateHash());
        }

        Assertions.assertTrue(player.isFinished());

        return inputs;
    }
}
