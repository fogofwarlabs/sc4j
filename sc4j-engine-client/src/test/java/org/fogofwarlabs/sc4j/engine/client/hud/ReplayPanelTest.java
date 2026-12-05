package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tests the engine default replay panel over an engine replay player: it shows the game time reached and the replay's end time with the
 * speed, a press on its progress bar seeks to the pointed share of the replay, and its buttons pause and play the player, step the pacer's speed
 * down and up and follow the next player, whose name the last button shows.
 */
final class ReplayPanelTest {
    private static final int WIDTH = 400;
    private static final int HEIGHT = 120;
    private static final int LINE_HEIGHT = 10;
    private static final int CHARACTER_WIDTH = 6;
    private static final float PANEL_LEFT = 20;
    private static final float PANEL_TOP = 10;
    private static final float PANEL_WIDTH = 300;
    private static final float PANEL_HEIGHT = 90;
    private static final @NotNull TickRate TICK_RATE = TickRate.ofMilliseconds(50);
    private static final int END_TICK = 5667;
    private static final int SNAPSHOT_INTERVAL = 1000;
    private static final @NotNull MapReference MAP = new MapReference("empty", new byte[0]);
    private static final int TICK = 1500;
    /**
     * The padding of the panel around its line, bar and buttons.
     */
    private static final float PADDING = 6;
    private static final float HALF_DIVISOR = 2;
    /**
     * The distance of a pressed point from the top left corner of a button.
     */
    private static final float BUTTON_INSET = 2;
    private static final @NotNull HudTexts TEXTS = new HudTexts(Locale.ENGLISH);

    /**
     * Keeps every drawn line and measures each character as one width.
     */
    private static final class RecordingFont implements Font {
        private final @NotNull List<@NotNull String> lines;

        private RecordingFont() {
            this.lines = new ArrayList<>();
        }

        @Override
        public int getLineHeight() {
            return LINE_HEIGHT;
        }

        @Override
        public @NotNull TextStyle getDefaultStyle() {
            return TextStyle.DEFAULT;
        }

        @Override
        public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
            return text.length() * CHARACTER_WIDTH;
        }

        @Override
        public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
            this.lines.add(text.toString());

            return x + this.measure(text, style);
        }
    }

    /**
     * Records what the panel asks of the viewer and seeks the player.
     */
    private static final class RecordingViewer implements ReplayPanel.Viewer {
        private final @NotNull ReplayPlayer player;
        private final @NotNull List<@NotNull String> calls;

        private RecordingViewer(@NotNull ReplayPlayer player) {
            this.player = player;
            this.calls  = new ArrayList<>();
        }

        /**
         * Seeks the playback to a tick at once ({@link ReplayPlayer#seek}) and fails the test on a failed seek.
         *
         * @param tick the tick, within the replay
         */
        @Override
        public void seek(int tick) {
            try {
                this.player.seek(tick);
            } catch (IOException exception) {
                Assertions.fail(exception);
            }

            this.calls.add("seek");
        }

        /**
         * @return the shown name of the player the viewer follows
         */
        @Override
        public @NotNull String getViewedPlayerName() {
            return "Dawnhold";
        }

        /**
         * Follows the next player.
         */
        @Override
        public void viewNextPlayer() {
            this.calls.add("next player");
        }
    }

    private static @NotNull UiLayer layerOf(@NotNull ReplayPanel panel) {
        UiLayer layer = panel.getLayer();

        if (layer != null) {
            return layer;
        }

        UiLayer host = new UiLayer("hud", Theme.EMPTY, false);

        host.add(panel);

        return host;
    }

    private static void press(@NotNull ReplayPanel panel, float x, float y) {
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false);

        Assertions.assertTrue(layerOf(panel).handleInput(press), "the panel takes the press");
    }

    private static float @NotNull [] findButtonCenter(@NotNull ReplayPanel panel, int button) {
        for (float y = panel.getY(); y < panel.getY() + panel.getHeight(); y++) {
            for (float x = panel.getX(); x < panel.getX() + panel.getWidth(); x++) {
                if (panel.findButtonAt(x, y) == button) {
                    return new float[]{x + BUTTON_INSET, y + BUTTON_INSET};
                }
            }
        }

        return Assertions.fail("the panel shows button " + button);
    }

    @Test
    void replay_panel_shows_the_game_time_and_seeks_pauses_steps_speed_and_follows_the_next_player() throws IOException {
        RecordingFont font = new RecordingFont();
        Game game = Game.create(new GameDefinition.Builder().setTickRate(TICK_RATE).build(), new GameSetup.Builder(MAP).build());
        ReplayPlayer player = new ReplayPlayer(game, TickInputs.NONE, END_TICK, SNAPSHOT_INTERVAL);
        RecordingViewer viewer = new RecordingViewer(player);
        ReplayPanel panel = new ReplayPanel(player, viewer, font, TEXTS);
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        player.seek(TICK);

        UiLayer layer = new UiLayer("hud", Theme.builder().set(Widget.FONT, font).build(), false);

        layer.add(panel);
        panel.setBounds(PANEL_LEFT, PANEL_TOP, PANEL_WIDTH, PANEL_HEIGHT);
        canvas.begin(WIDTH, HEIGHT);
        layerOf(panel).draw(canvas);
        canvas.end();

        Assertions.assertEquals(List.of("1:15 / 4:43", "x1", TEXTS.get(HudText.REPLAY_PAUSE), TEXTS.get(HudText.REPLAY_SLOWER),
                                        TEXTS.get(HudText.REPLAY_FASTER), "Dawnhold"),
                                font.lines);

        long middle = panel.findTickAt(PANEL_LEFT + PANEL_WIDTH / HALF_DIVISOR, PANEL_TOP + PADDING + LINE_HEIGHT + PADDING);

        Assertions.assertEquals(END_TICK / HALF_DIVISOR, middle, 1, "the middle of the bar is the middle of the replay");

        press(panel, PANEL_LEFT + PANEL_WIDTH / HALF_DIVISOR, PANEL_TOP + PADDING + LINE_HEIGHT + PADDING);

        Assertions.assertEquals(middle, player.getTick());

        player.getPacer().setSpeed(SimulationPacer.DEFAULT_SPEED_STEPS.get(1));

        for (int button = 0; button < ReplayPanel.BUTTON_COUNT; button++) {
            float[] center = findButtonCenter(panel, button);

            press(panel, center[0], center[1]);

            if (button == ReplayPanel.SLOWER_BUTTON) {
                Assertions.assertEquals(SimulationPacer.NORMAL_SPEED, player.getPacer().getSpeed(), "the slower button steps the pacer down");
            }
        }

        Assertions.assertEquals(List.of("seek", "next player"), viewer.calls);
        Assertions.assertEquals(SimulationPacer.DEFAULT_SPEED_STEPS.get(1), player.getPacer().getSpeed(), "the faster button steps the pacer up");
        Assertions.assertTrue(player.isPaused(), "the pause button pauses the player");

        font.lines.clear();
        canvas.begin(WIDTH, HEIGHT);
        layerOf(panel).draw(canvas);
        canvas.end();

        Assertions.assertEquals("Paused", font.lines.get(1), "a paused playback says so instead of its speed");
        Assertions.assertEquals(TEXTS.get(HudText.REPLAY_PLAY), font.lines.get(2), "the pause button plays a paused playback");
    }
}
