package org.fogofwarlabs.sc4j.engine.client;

import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Starts an engine-only client session of the skirmish map without installed game data: two engine default computer players (wardens and raiders), a
 * neutral player and the person of {@link #LOCAL_SLOT}, whose commands go through the session's local command queue. The game's command types
 * are the order command type of {@link #ORDER_COMMAND_ID} ({@link #getOrders()}).
 */
public final class SkirmishSessionScenario {
    /**
     * The slot of the local player, a person on the wardens' team.
     */
    public static final int LOCAL_SLOT = 3;
    /**
     * The id of the order command type of the game's command types.
     */
    public static final int ORDER_COMMAND_ID = 0;
    /**
     * The team colours by colour index: blue, red, grey and teal.
     */
    public static final @NotNull List<@NotNull Integer> TEAM_COLORS = List.of(0x2050E0, 0xE03020, 0xA0A0A0, 0x20C0C0);

    private static final long SEED = 0x5C4A_2026_1105L;

    /**
     * Creates the engine game screen of a session with the engine parts, in the square projection, with the content's ids as names and the
     * English texts.
     *
     * @param session the session the screen shows
     * @param view    the view of the session's game
     * @param canvas  the canvas the screen draws on
     * @param layers  the client's layer stack
     * @param font    the font of the HUD texts
     * @return the created {@link GameScreen} instance
     */
    public static @NotNull GameScreen createScreen(@NotNull GameSession session, @NotNull GameView view, @NotNull Canvas canvas,
                                                   @NotNull UiLayerStack layers, @NotNull Font font) {
        return new GameScreen.Builder(session, view, canvas, layers, font, new SquareProjection(), type -> type.getId().getName(), Locale.ENGLISH)
                .build();
    }

    /**
     * Returns the engine selection of a screen with the engine selection part, which the tests change.
     *
     * @param screen the screen
     * @return the selection
     */
    public static @NotNull OrderedSelection getOrderedSelection(@NotNull GameScreen screen) {
        return Assertions.assertInstanceOf(OrderedSelection.class, screen.getSelection());
    }

    private final @NotNull SkirmishScenario scenario;
    private final @NotNull MapModel map;

    private final @NotNull IssueOrderCommandType orders;
    private final @NotNull CommandRegistry<CommandType<?>> commands;

    private final @NotNull GameSession session;
    private final @NotNull GameView view;

    /**
     * Creates a {@link SkirmishSessionScenario} instance: loads the map, creates the game, places the map's units and opens a local session
     * with the engine default view of the local player.
     *
     * @throws IOException if the map cannot be read
     */
    public SkirmishSessionScenario() throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);

        this.scenario = new SkirmishScenario();
        this.map      = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);

        this.orders   = new IssueOrderCommandType(ORDER_COMMAND_ID);
        this.commands = new CommandRegistry<>(ORDER_COMMAND_ID + 1);

        this.commands.register(this.orders);
        this.commands.freeze();

        GameSetup setup = new GameSetup.Builder(new MapReference(this.map.getName(), contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .addPlayer(new PlayerSlot(LOCAL_SLOT, ControllerKind.HUMAN, 0, LOCAL_SLOT, this.scenario.getWardens()))
                .setSeed(SEED)
                .build();
        Game game = Game.create(this.scenario.createDefinition(this.map).build(), setup);
        Player localPlayer = game.getPlayer(LOCAL_SLOT);

        this.session = SessionFactory.createLocal(game, this.commands, localPlayer);
        this.view    = new StandardGameView.Builder(game).setLocalPlayer(localPlayer)
                                                         .setResourceKinds(this.scenario.getResourceKinds())
                                                         .setTeamColors(TEAM_COLORS)
                                                         .build();
    }

    /**
     * @return the skirmish content
     */
    public @NotNull SkirmishScenario getScenario() {
        return this.scenario;
    }

    /**
     * @return the loaded map
     */
    public @NotNull MapModel getMap() {
        return this.map;
    }

    /**
     * @return the order command type of the game's command types
     */
    public @NotNull IssueOrderCommandType getOrders() {
        return this.orders;
    }

    /**
     * @return the game's command types by id
     */
    public @NotNull CommandRegistry<CommandType<?>> getCommands() {
        return this.commands;
    }

    /**
     * @return the local session
     */
    public @NotNull GameSession getSession() {
        return this.session;
    }

    /**
     * @return the engine default view of the game for the local player
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * Runs ticks of the session's game.
     *
     * @param ticks the number of ticks
     */
    public void runTicks(int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            this.session.runTick();
        }
    }
}
