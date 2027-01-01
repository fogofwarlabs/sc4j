package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.FixedFontFixture;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tests the network waiting dialog of the engine game screen: when it shows, its countdowns, its drop button, the presses it ends and a game's own
 * dialog.
 */
final class WaitingDialogTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int LINE_HEIGHT = 6;
    private static final float CHARACTER_WIDTH = 5;
    private static final long OVERDUE_MILLIS = 2000;
    private static final long DROP_REQUEST_MILLIS = 5000;
    private static final long DROP_MILLIS = 10000;
    private static final long LATER_MILLIS = 3500;
    private static final long DROPPABLE_MILLIS = 6000;
    private static final int DROP_REQUEST_SECONDS = 2;
    private static final int DROP_SECONDS = 4;
    private static final int REMOTE_SLOT = 0;
    private static final float HALF_DIVISOR = 2;
    private static final @NotNull String REMOTE_NAME = "Morgan#a1b2c3";

    /**
     * Stalls at the barrier: it never receives a turn, and its waiting state is the test's.
     */
    private static final class StalledTransport implements LockstepTransport {
        private final @NotNull WaitingPeers waiting;

        private StalledTransport() {
            this.waiting = new WaitingPeers(new WaitingTimes(OVERDUE_MILLIS, DROP_REQUEST_MILLIS, DROP_MILLIS));
        }

        @Override
        public int getTurnsInTransit() {
            return 1;
        }

        @Override
        public void sendTurn(byte @NotNull [] turn) {
            // The turn goes nowhere.
        }

        @Override
        public @Nullable List<@NotNull PeerTurn> receiveTurns() {
            return null;
        }

        @Override
        public @NotNull WaitingPeers findWaitingState() {
            return this.waiting;
        }
    }

    /**
     * Counts the button presses.
     */
    private static final class PressListener implements HudListener {
        private int pressCount;

        private PressListener() {
            this.pressCount = 0;
        }

        @Override
        public void onButtonPressed() {
            this.pressCount++;
        }
    }

    /**
     * Counts the cancels of an area's presses.
     */
    private static final class CountingCancels implements HudPressHandler {
        private int cancelCount;

        private CountingCancels() {
            this.cancelCount = 0;
        }

        /**
         * Called when the layer drops the press of the area without a release, for example when the area is hidden or the HUD closes. Nothing
         * activates.
         *
         * @param area the area whose press ended
         */
        @Override
        public void onPressCancelled(@NotNull HudArea area) {
            this.cancelCount++;
        }
    }

    private static @NotNull GameSession createNetworkSession(@NotNull SkirmishSessionScenario skirmish, @NotNull LockstepTransport transport,
                                                             @NotNull LockstepPeer remote) {
        Game game = skirmish.getSession().getGame();
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(1);
        Player localPlayer = game.getPlayer(SkirmishSessionScenario.LOCAL_SLOT);

        commands.freeze();

        LockstepPeer local = new LockstepPeer(0);
        SessionRoster roster = SessionRoster.of(List.of(local, remote), List.of(localPlayer, game.getPlayer(REMOTE_SLOT)), local);
        LockstepSession lockstep = new LockstepSession(game, transport, commands, roster, new TurnSchedule(1, 1), new NetworkEvents());

        return SessionFactory.createNetwork(new DirectWorkService().getRoot(), lockstep, commands, localPlayer);
    }

    /**
     * Creates a screen whose waiting dialog factory adds each dialog it creates to a list.
     */
    private static @NotNull GameScreen createScreenOfDialog(@NotNull GameSession session, @NotNull SkirmishSessionScenario skirmish,
                                                            @NotNull Canvas canvas, @NotNull UiLayerStack layers,
                                                            @NotNull List<@NotNull WaitingDialog> created) {
        return new GameScreen.Builder(session, skirmish.getView(), canvas, layers, new FixedFontFixture(CHARACTER_WIDTH, LINE_HEIGHT), new SquareProjection(),
                                      type -> type.getId().getName(), Locale.ENGLISH)
                .setWaitingDialog(context -> {
                    SessionStatus network = context.getSession().findNetworkStatus();

                    Assertions.assertNotNull(network);

                    WaitingDialog dialog = new WaitingDialog(network, context.getFont(), context.getTexts(), Theme.EMPTY);

                    created.add(dialog);

                    return dialog;
                })
                .build();
    }

    private static void press(@NotNull UiLayerStack layers, @NotNull GameScreen screen, float x, float y) {
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false);
        InputEvent release = InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y);

        if (!layers.handleInput(press)) {
            screen.handleInput(press);
        }

        if (!layers.handleInput(release)) {
            screen.handleInput(release);
        }
    }

    @Test
    void a_screen_can_show_a_network_session_without_a_waiting_dialog() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = createNetworkSession(skirmish, new StalledTransport(), new LockstepPeer(1));
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        try (GameScreen screen = new GameScreen.Builder(session, skirmish.getView(), canvas, new UiLayerStack(), new FixedFontFixture(CHARACTER_WIDTH, LINE_HEIGHT),
                                                        new SquareProjection(), type -> type.getId().getName(), Locale.ENGLISH)
                .setWaitingDialog(context -> Assertions.fail("The factory of the dialog is not called."))
                .setWaitingDialogShown(false)
                .build()) {
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertNull(screen.findWaitingDialog());
        }
    }

    @Test
    void waiting_dialog_shows_the_overdue_players_and_drops_them_on_a_press_once_allowed() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        LockstepPeer remote = new LockstepPeer(1);
        StalledTransport transport = new StalledTransport();
        GameSession session = createNetworkSession(skirmish, transport, remote);
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        PressListener listener = new PressListener();
        UiLayerStack layers = new UiLayerStack();

        try (GameScreen localScreen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas,
                                                                           new UiLayerStack(), new FixedFontFixture(CHARACTER_WIDTH, LINE_HEIGHT));
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, layers, new FixedFontFixture(CHARACTER_WIDTH, LINE_HEIGHT))) {
            WaitingDialog dialog = screen.findWaitingDialog();

            Assertions.assertNull(localScreen.findWaitingDialog(), "a local game has no waiting dialog");
            Assertions.assertNotNull(dialog);

            screen.addListener(listener);
            dialog.setPeerNames(peer -> peer == remote ? REMOTE_NAME : "");
            transport.findWaitingState().update(List.of(remote), 0);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertFalse(dialog.isWaiting(), "an awaited player is not overdue at once");
            Assertions.assertFalse(layers.contains(dialog));
            Assertions.assertEquals(0, dialog.getWidth());

            transport.findWaitingState().update(List.of(remote), LATER_MILLIS);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertTrue(dialog.isWaiting());
            Assertions.assertEquals(DROP_REQUEST_SECONDS, dialog.getCountdownSeconds());
            Assertions.assertEquals(DROP_REQUEST_SECONDS, dialog.getCountdownSeconds(remote), "the row counts down to the drop request");
            Assertions.assertFalse(dialog.getDropButton().isEnabled(), "nobody may be dropped yet");
            Assertions.assertEquals(WIDTH / HALF_DIVISOR, dialog.getX() + dialog.getWidth() / HALF_DIVISOR,
                                    "the dialog stands at the world's center");
            Assertions.assertEquals((StandardHudLayout.RESOURCE_BAR_HEIGHT + HEIGHT - StandardHudLayout.PANEL_HEIGHT) / HALF_DIVISOR,
                                    dialog.getY() + dialog.getHeight() / HALF_DIVISOR);
            Assertions.assertTrue(dialog.getWidth() >=
                                  REMOTE_NAME.length() * CHARACTER_WIDTH + 2 * dialog.getTheme().getSize(HudStyles.DIALOG_PADDING));

            float insideX = dialog.getX() + dialog.getTheme().getSize(HudStyles.DIALOG_PADDING);
            float insideY = dialog.getY() + dialog.getTheme().getSize(HudStyles.DIALOG_PADDING);

            press(layers, screen, insideX, insideY);

            Assertions.assertEquals(0, listener.pressCount, "a press beside the button presses nothing");
            Assertions.assertTrue(screen.getSelection().isEmpty(), "the press does not reach the world");

            float buttonX = dialog.getX() + dialog.getWidth() - dialog.getTheme().getSize(HudStyles.DIALOG_PADDING) - 2;
            float buttonY = dialog.getY() + dialog.getHeight() - dialog.getTheme().getSize(HudStyles.DIALOG_PADDING) - 2;

            Assertions.assertTrue(dialog.isDropButtonAt(buttonX, buttonY));

            press(layers, screen, buttonX, buttonY);

            Assertions.assertEquals(0, listener.pressCount, "the disabled drop button presses nothing");
            Assertions.assertEquals(List.of(), transport.findWaitingState().takeDueDrops());

            transport.findWaitingState().update(List.of(remote), DROPPABLE_MILLIS);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertTrue(dialog.getDropButton().isEnabled());
            Assertions.assertEquals(DROP_SECONDS, dialog.getCountdownSeconds(remote), "the row counts down to the drop");

            press(layers, screen, buttonX, buttonY);

            Assertions.assertEquals(1, listener.pressCount, "the drop button counts as a button press");
            Assertions.assertEquals(List.of(remote), transport.findWaitingState().takeDueDrops(), "the press requests the overdue player's drop");

            transport.findWaitingState().clear();
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertFalse(dialog.isWaiting(), "the dialog goes once nobody is awaited");
            Assertions.assertFalse(layers.contains(dialog));
        }
    }

    @Test
    void minimap_drag_released_over_the_waiting_dialog_ends() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        LockstepPeer remote = new LockstepPeer(1);
        StalledTransport transport = new StalledTransport();
        GameSession session = createNetworkSession(skirmish, transport, remote);
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), new FixedFontFixture(CHARACTER_WIDTH, LINE_HEIGHT))) {
            WaitingDialog dialog = screen.findWaitingDialog();
            Minimap minimap = Assertions.assertInstanceOf(Minimap.class, screen.getHud().findMinimapDisplay());
            Camera camera = screen.getCamera();

            Assertions.assertNotNull(dialog);

            transport.findWaitingState().update(List.of(remote), 0);
            transport.findWaitingState().update(List.of(remote), LATER_MILLIS);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertTrue(dialog.isWaiting());

            float insideX = dialog.getX() + dialog.getTheme().getSize(HudStyles.DIALOG_PADDING);
            float insideY = dialog.getY() + dialog.getTheme().getSize(HudStyles.DIALOG_PADDING);

            screen.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, minimap.getX() + minimap.getWidth() / HALF_DIVISOR,
                                                              minimap.getY() + minimap.getHeight() / HALF_DIVISOR, false));

            Assertions.assertTrue(minimap.isDragging());

            float centerX = camera.getX();

            screen.handleInput(InputEvent.createPointerMoved(minimap.getX(), minimap.getY()));

            Assertions.assertNotEquals(centerX, camera.getX(), "the drag follows the pointer");

            float cameraX = camera.getX();
            float cameraY = camera.getY();

            screen.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, insideX, insideY));

            Assertions.assertFalse(minimap.isDragging(), "the release over the dialog ends the drag");

            screen.handleInput(InputEvent.createPointerMoved(minimap.getX() + minimap.getWidth() / HALF_DIVISOR,
                                                             minimap.getY() + minimap.getHeight() / HALF_DIVISOR));

            Assertions.assertEquals(cameraX, camera.getX(), "a later move leaves the camera alone");
            Assertions.assertEquals(cameraY, camera.getY());
        }
    }

    @Test
    void waiting_dialog_cancels_the_press_the_hud_holds_when_it_opens() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        LockstepPeer remote = new LockstepPeer(1);
        StalledTransport transport = new StalledTransport();
        GameSession session = createNetworkSession(skirmish, transport, remote);
        UiLayerStack layers = new UiLayerStack();
        CountingCancels presses = new CountingCancels();
        HudArea area = new HudArea(HudHitShape.RECTANGLE, presses);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      layers, new FixedFontFixture(CHARACTER_WIDTH, LINE_HEIGHT))) {
            WaitingDialog dialog = screen.findWaitingDialog();
            HudLayer hud = screen.getHud();

            Assertions.assertNotNull(dialog);

            hud.setConsolePlate(() -> area);
            hud.setMinimapDisplay(null);
            hud.setSelectionDisplay(null);
            hud.setCommandDisplay(null);
            screen.layOut(WIDTH, HEIGHT);

            float x = area.getLeft() + area.getWidth() / HALF_DIVISOR;
            float y = area.getTop() + area.getHeight() / HALF_DIVISOR;

            screen.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false));

            Assertions.assertTrue(area.isPressed());

            transport.findWaitingState().update(List.of(remote), 0);
            transport.findWaitingState().update(List.of(remote), LATER_MILLIS);
            screen.layOut(WIDTH, HEIGHT);

            Assertions.assertTrue(layers.contains(dialog));
            Assertions.assertFalse(area.isPressed(), "the HUD drops its press when the dialog opens");
            Assertions.assertEquals(1, presses.cancelCount);
            Assertions.assertTrue(layers.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y)), "the dialog takes the release");
        }
    }

    @Test
    void a_game_builds_the_screen_with_its_own_waiting_dialog_which_only_a_network_session_creates() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        LockstepPeer remote = new LockstepPeer(1);
        StalledTransport transport = new StalledTransport();
        GameSession session = createNetworkSession(skirmish, transport, remote);
        Canvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        UiLayerStack layers = new UiLayerStack();
        List<WaitingDialog> created = new ArrayList<>();
        WaitingDialog shown;

        try (GameScreen localScreen = createScreenOfDialog(skirmish.getSession(), skirmish, canvas, new UiLayerStack(), created);
             GameScreen screen = createScreenOfDialog(session, skirmish, canvas, layers, created)) {
            shown = created.getFirst();

            Assertions.assertNull(localScreen.findWaitingDialog(), "a local session creates no waiting dialog");
            Assertions.assertEquals(1, created.size());
            Assertions.assertSame(shown, screen.findWaitingDialog());

            transport.findWaitingState().update(List.of(remote), 0);
            transport.findWaitingState().update(List.of(remote), LATER_MILLIS);
            screen.layOut(WIDTH, HEIGHT);

            Assertions.assertTrue(layers.contains(shown), "the screen shows the game's dialog while the session waits");
        }

        Assertions.assertFalse(layers.contains(shown), "the closed screen removes the dialog");
    }
}
