package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.ShownSession;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorDomain;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspectorRequest;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Runs an offscreen client with a control port and a program connected to it: frames of the client run while the program waits for an answer, and
 * each frame increases the host time by {@value #FRAME_MILLIS} milliseconds. The scenes play the skirmish content on Twin Rocks with computer
 * players.
 */
final class ControlledClientScenario implements AutoCloseable {
    /**
     * The host time between two frames in milliseconds.
     */
    static final long FRAME_MILLIS = 16;
    /**
     * The duration of one tick of the games in milliseconds.
     */
    static final long TICK_MILLIS = 50;

    private static final long SEED = 0x5C4A_2026_1230L;
    private static final int WARDEN_SLOT = 0;
    private static final int RAIDER_SLOT = 1;
    private static final int NEUTRAL_SLOT = 2;

    private static final long WAIT_SECONDS = 20L;

    /**
     * Records the times of its updates and the input, and shows no game.
     */
    static class RecordingScene implements ClientScene {
        private final @NotNull List<@NotNull Long> times;
        private final @NotNull List<@NotNull InputEvent> events;

        private int drawnFrames;

        RecordingScene() {
            this.times  = new ArrayList<>();
            this.events = new ArrayList<>();

            this.drawnFrames = 0;
        }

        /**
         * @return the client time of each update in milliseconds
         */
        final @NotNull List<@NotNull Long> getTimes() {
            return this.times;
        }

        /**
         * @return the input events that the scene received
         */
        final @NotNull List<@NotNull InputEvent> getEvents() {
            return this.events;
        }

        /**
         * @return the number of frames that the scene drew
         */
        final int getDrawnFrames() {
            return this.drawnFrames;
        }

        @Override
        public void open(@NotNull SceneClient context) throws IOException {
        }

        @Override
        public void update(long time) {
            this.times.add(time);
        }

        @Override
        public void draw(@NotNull Canvas surface) {
            this.drawnFrames++;
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            this.events.add(event);

            return true;
        }

        @Override
        public void close() {
        }
    }

    /**
     * Holds the selection of the local player, a machine part of the state of a game.
     */
    private static final class SelectionSystem implements GameSystem, StateHashContributor, SnapshotContributor {
        private static final @NotNull SystemKey<SelectionSystem> KEY = SystemKey.of("selection", SelectionSystem.class);

        private int selected;

        private SelectionSystem() {
            this.selected = 0;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(KEY.getName(), this, StateScope.MACHINE);
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.selected);
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.selected);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.selected = reader.readInt();
        }
    }

    /**
     * Plays a game of computer players and records the elapsed time of each update and the client time of each tick. The scene stays open after a
     * tick that fails.
     */
    static final class GameScene extends RecordingScene {
        private final @NotNull Game game;
        private final @NotNull CommandRegistry<CommandType<?>> commands;
        private final @NotNull SimulationPacer pacer;

        private final @NotNull List<@NotNull Long> elapsedTimes;
        private final @NotNull List<@NotNull Long> tickTimes;

        private @Nullable ShownSession held;

        private GameScene(@NotNull Game game) {
            this.game     = game;
            this.commands = new StandardCommands.Builder().build().getRegistry();
            this.pacer    = new SimulationPacer(game.getDefinition().getTickRate());

            this.elapsedTimes = new ArrayList<>();
            this.tickTimes    = new ArrayList<>();

            this.held = null;
        }

        /**
         * @return the game
         */
        @NotNull Game getGame() {
            return this.game;
        }

        /**
         * @return the elapsed time of each update in milliseconds
         */
        @NotNull List<@NotNull Long> getElapsedTimes() {
            return this.elapsedTimes;
        }

        /**
         * @return the client time of each tick in milliseconds
         */
        @NotNull List<@NotNull Long> getTickTimes() {
            return this.tickTimes;
        }

        /**
         * Decides the game for the first player.
         */
        void decide() {
            this.game.getOutcome().decide(this.game.getPlayer(WARDEN_SLOT), PlayerOutcome.VICTORY);
            this.game.getOutcome().decide(this.game.getPlayer(RAIDER_SLOT), PlayerOutcome.DEFEAT);
        }

        /**
         * Selects a unit for the local player of this machine.
         *
         * @param selected the number of the unit
         */
        void select(int selected) {
            this.game.getSystem(SelectionSystem.KEY).selected = selected;
        }

        @Override
        public void open(@NotNull SceneClient context) {
            ShownSession opened = new ShownSession(context);

            this.held = opened;

            this.pacer.setGameClock(this.game.getClock());
            opened.open(SessionFactory.createLocal(context.getWork(), this.game, this.commands), this.pacer);
        }

        @Override
        public void update(long time) {
            GameSession session = Objects.requireNonNull(Objects.requireNonNull(this.held).findSession());
            long elapsed = this.getTimes().isEmpty() ? 0 : time - this.getTimes().getLast();

            super.update(time);

            this.elapsedTimes.add(elapsed);

            try {
                this.pacer.update(elapsed, () -> {
                    this.tickTimes.add(time);

                    return !this.game.getOutcome().isGameOver() && session.runTick();
                });
            } catch (IllegalStateException exception) {
                if (this.game.getTickRunner().findFailure() != exception) {
                    throw exception;
                }
            }
        }

        @Override
        public void close() {
            ShownSession opened = this.held;

            if (opened != null) {
                opened.close();
            }

            this.game.close();
        }
    }

    /**
     * Keeps the last request of the program without an answer, which reports whether its connection is open.
     */
    private static final class ConnectionDomain implements ScriptInspectorDomain {
        private static final @NotNull String NAME = "Connection";

        private @Nullable ScriptInspectorRequest request;

        private ConnectionDomain() {
            this.request = null;
        }

        @Override
        public @NotNull String getName() {
            return NAME;
        }

        @Override
        public void handleRequest(@NotNull ScriptInspectorRequest request) {
            this.request = request;
        }
    }


    private final @NotNull ModHost host;
    private final @NotNull SceneClient client;

    private final @NotNull ConnectionDomain connection;
    private @Nullable DevToolsClientScenario program;

    private long hostTime;
    private int width;
    private int height;

    /**
     * Creates a {@link ControlledClientScenario} instance whose client did not start.
     *
     * @param storage the folder of the test install
     * @throws IOException  if the storage folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    ControlledClientScenario(@NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        this.host   = ClientLaunchScenario.openHost(storage, List.of());
        this.client = ClientLaunchScenario.createClient(this.host, new LaunchRequest.Builder().setControlPort(0).build(), canvas);

        this.connection = new ConnectionDomain();
        this.program    = null;

        this.hostTime = 0L;
        this.width    = ClientLaunchScenario.WIDTH;
        this.height   = ClientLaunchScenario.HEIGHT;

        this.getControl().addDomain(this.connection);
    }

    /**
     * @return the client
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the control of the client
     */
    @NotNull ClientControl getControl() {
        return Objects.requireNonNull(this.client.findControl());
    }

    /**
     * @return the connected program
     */
    @NotNull DevToolsClientScenario getProgram() {
        return Objects.requireNonNull(this.program);
    }

    /**
     * @return the host time of the last frame in milliseconds
     */
    long getHostTime() {
        return this.hostTime;
    }

    /**
     * Minimizes the window or restores it.
     *
     * @param minimized {@code true} to minimize the window, {@code false} to restore it
     */
    void setMinimized(boolean minimized) {
        this.width  = minimized ? 0 : ClientLaunchScenario.WIDTH;
        this.height = minimized ? 0 : ClientLaunchScenario.HEIGHT;
    }


    /**
     * Creates a scene of a new game, always of the same seed.
     *
     * @return the scene
     * @throws IOException if the map cannot be read
     */
    @NotNull GameScene createGameScene() throws IOException {
        return this.createGameScene(game -> {
        });
    }

    /**
     * Creates a scene of a new game, always of the same seed.
     *
     * @param phase a phase that runs last in each tick
     * @return the scene
     * @throws IOException if the map cannot be read
     */
    @NotNull GameScene createGameScene(@NotNull TickPhase phase) throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        SkirmishScenario content = new SkirmishScenario();
        MapModel map = new JsonMapLoader(content.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameSetup setup = new GameSetup.Builder(MapReference.create(map.getName(), contents))
                .addPlayer(new PlayerSlot(WARDEN_SLOT, ControllerKind.COMPUTER, Team.of(WARDEN_SLOT), WARDEN_SLOT, content.getWardens()))
                .addPlayer(new PlayerSlot(RAIDER_SLOT, ControllerKind.COMPUTER, Team.of(RAIDER_SLOT), RAIDER_SLOT, content.getRaiders()))
                .addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, Team.of(NEUTRAL_SLOT), NEUTRAL_SLOT, null))
                .setSeed(SEED)
                .build();

        GameDefinition definition = content.createDefinition(map)
                                           .useSystem(SelectionSystem.KEY, context -> new SelectionSystem())
                                           .addTickPhase(phase)
                                           .build();

        return new GameScene(Game.create(definition, setup));
    }

    /**
     * Starts the client on a scene and connects the program, which enables the events of the control.
     *
     * @param scene the first scene
     * @throws IOException          if the scene cannot be opened or the program cannot connect
     * @throws ModException         if the mod refuses the launch request
     * @throws InterruptedException if the thread is interrupted while the program connects
     */
    void start(@NotNull ClientScene scene) throws IOException, ModException, InterruptedException {
        this.client.start(started -> scene);
        this.program = this.connect();

        this.program.post(ConnectionDomain.NAME + ".keep", Map.of());

        for (String domain : List.of("Game", "Page", "Input")) {
            this.program.call(domain + ".enable", Map.of());
        }
    }

    /**
     * Starts the client on the scene of a new game and connects the program.
     *
     * @return the scene
     * @throws IOException          if the map cannot be read, the scene cannot be opened or the program cannot connect
     * @throws ModException         if the mod refuses the launch request
     * @throws InterruptedException if the thread is interrupted while the program connects
     */
    @NotNull GameScene startGame() throws IOException, ModException, InterruptedException {
        GameScene scene = this.createGameScene();

        this.start(scene);

        return scene;
    }

    /**
     * Connects a program to the control.
     *
     * @return the program
     * @throws IOException          if the program cannot connect
     * @throws InterruptedException if the thread is interrupted while the program connects
     */
    @NotNull DevToolsClientScenario connect() throws IOException, InterruptedException {
        return DevToolsClientScenario.connect(URI.create(this.getControl().getSocketUrl()).getPort(), this::runFrame);
    }

    /**
     * Runs a frame of the client.
     */
    void runFrame() {
        this.hostTime += FRAME_MILLIS;

        try {
            this.client.runFrame(this.hostTime, this.width, this.height);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Runs frames of the client.
     *
     * @param frames the number of frames
     */
    void runFrames(int frames) {
        for (int frame = 0; frame < frames; frame++) {
            this.runFrame();
        }
    }

    /**
     * Runs frames of the client until a condition is {@code true}. Fails if it is still {@code false} after {@value #WAIT_SECONDS} seconds.
     *
     * @param condition the condition, tested before each frame
     */
    void runUntil(@NotNull BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!condition.getAsBoolean()) {
            Assertions.assertTrue(System.nanoTime() < deadline, "the condition is still false after the time limit");

            this.runFrame();
        }
    }

    /**
     * Waits until the program is not connected and runs no frame meanwhile. Fails if it is still connected after {@value #WAIT_SECONDS} seconds.
     */
    void awaitDisconnected() {
        ScriptInspectorRequest kept = Objects.requireNonNull(this.connection.request);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (kept.isConnected()) {
            Assertions.assertTrue(System.nanoTime() < deadline, "the program did not disconnect in time");

            Thread.onSpinWait();
        }
    }

    /**
     * Calls a method of the control and returns its result.
     *
     * @param method the method with its domain
     * @return the result
     */
    @NotNull Map<String, Object> call(@NotNull String method) {
        return this.getProgram().call(method, Map.of());
    }

    /**
     * Advances the game and returns the result.
     *
     * @param ticks the ticks
     * @return the result
     */
    @NotNull Map<String, Object> advance(int ticks) {
        return this.getProgram().call("Game.advance", Map.of("ticks", ticks));
    }

    /**
     * Sends a request that must fail.
     *
     * @param method     the method with its domain
     * @param parameters the parameters
     * @return the error
     */
    @NotNull Map<String, Object> callFailing(@NotNull String method, @NotNull Map<String, Object> parameters) {
        Map<String, Object> answer = this.getProgram().send(method, parameters);

        Assertions.assertNotNull(answer.get("error"), () -> method + " did not fail: " + answer);

        return DevToolsClientScenario.asObject(answer.get("error"));
    }

    /**
     * Closes the connection, the client with its scenes and the mod's host.
     */
    @Override
    public void close() {
        DevToolsClientScenario connected = this.program;

        IgnoreException.execute(
                () -> {
                    if (connected != null) {
                        connected.close();
                    }
                },
                this.client::close,
                this.host::close
        );
    }
}
