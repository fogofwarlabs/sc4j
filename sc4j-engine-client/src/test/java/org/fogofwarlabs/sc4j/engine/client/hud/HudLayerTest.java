package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.OrderAction;
import org.fogofwarlabs.sc4j.engine.client.console.Console;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the HUD roles: a game fills roles with parts of its own, the game screen works them through their contracts (a part set later gets the
 * command buttons and the viewed player), the engine layout places whatever fills the roles in the roles' drawing order, and the HUD closes the
 * parts it replaces and holds.
 */
final class HudLayerTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int LINE_HEIGHT = 10;
    private static final int TICKS = 8;
    private static final int COMMAND_ID = 0;
    private static final int MESSAGE_LINES = 2;
    private static final long UPDATE_MILLISECONDS = 40;
    private static final float MAP_ASPECT = 2;

    /**
     * Measures nothing and draws nothing.
     */
    private static final class EmptyFont implements Font {
        /**
         * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
         */
        @Override
        public int getLineHeight() {
            return LINE_HEIGHT;
        }

        /**
         * @return the style of the forms without one: the font's own colour codes and kerning at one canvas unit per font unit
         */
        @Override
        public @NotNull TextStyle getDefaultStyle() {
            return TextStyle.DEFAULT;
        }


        /**
         * Measures how far the pen moves over a line in a style.
         *
         * @param text  the line, without line breaks
         * @param style the style: its colour codes do not advance, its kerning and scale apply
         * @return the advance of the line in canvas units
         */
        @Override
        public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
            return 0;
        }

        /**
         * Draws a line in a style. The pen starts at {@code x} and moves by each advance times the style's scale, in canvas units.
         *
         * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
         * @param text   the line, without line breaks
         * @param x      the left edge of the pen in canvas units
         * @param y      the line top in canvas units
         * @param color  the packed {@code 0xRRGGBBAA} colour the line starts in
         * @param style  the style of the line
         * @return the pen position after the line
         */
        @Override
        public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
            return x;
        }
    }

    /**
     * Fills the minimap role of a game: keeps what the screen and the layout ask of it and picks one target everywhere.
     */
    private static final class GameMinimap extends Widget implements MinimapDisplay {
        private final @NotNull CommandTarget target;

        private long updatedMilliseconds;
        private boolean closed;

        private GameMinimap() {
            this.target = CommandTarget.at(1, 1);

            this.updatedMilliseconds = 0;
            this.closed              = false;
        }

        /**
         * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
         */
        @Override
        public @NotNull Widget getWidget() {
            return this;
        }

        /**
         * @return the width-to-height ratio of the map as the minimap shows it, positive, which the layout keeps
         */
        @Override
        public float getMapAspect() {
            return MAP_ASPECT;
        }


        /**
         * Lets time pass for what the minimap animates, for example its pings.
         *
         * @param milliseconds the time since the last frame
         */
        @Override
        public void update(long milliseconds) {
            this.updatedMilliseconds += milliseconds;
        }

        /**
         * Marks a world position for a while with a ping of a kind, for example where a unit of the local player is attacked.
         *
         * @param worldX the world x
         * @param worldY the world y
         * @param kind   the kind of the ping, for example {@link MinimapPingKind#ALERT}
         */
        @Override
        public void addPing(int worldX, int worldY, @NotNull MinimapPingKind kind) {
        }

        /**
         * Marks a world position for a while with a ping in a player's colour, for example where an ally points.
         *
         * @param worldX the world x
         * @param worldY the world y
         * @param player the player whose colour the ping shows
         */
        @Override
        public void addPing(int worldX, int worldY, @NotNull Player player) {
        }

        /**
         * Picks the target at a framebuffer position.
         *
         * @param x the framebuffer column
         * @param y the framebuffer row
         * @return the target, or {@code null} if the position shows no map (for example the HUD)
         */
        @Override
        public @Nullable CommandTarget pick(float x, float y) {
            return this.target;
        }

        /**
         * Draws the widget itself, without its children.
         *
         * @param canvas the canvas that draws
         * @param theme  the theme
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }


        /**
         * Disposes resources.
         * <p>
         * The HUD closes a part it replaces and every part it holds when it closes.
         */
        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * Fills the resource display role of a game: keeps the viewed player.
     */
    private static final class GameResources extends Widget implements ResourceDisplay {
        private @Nullable Player viewedPlayer;

        private GameResources() {
            this.viewedPlayer = null;
        }

        /**
         * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
         */
        @Override
        public @NotNull Widget getWidget() {
            return this;
        }

        /**
         * @return the player whose resources a session without local player shows, or {@code null} for none
         */
        @Override
        public @Nullable Player getViewedPlayer() {
            return this.viewedPlayer;
        }

        /**
         * Sets the player whose resources a session without local player shows, for example the player a replay's viewer follows.
         *
         * @param player the player, or {@code null} to show none
         * @param name   the player's shown name
         */
        @Override
        public void setViewedPlayer(@Nullable Player player, @NotNull String name) {
            this.viewedPlayer = player;
        }


        /**
         * Draws the widget itself, without its children.
         *
         * @param canvas the canvas that draws
         * @param theme  the theme
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    /**
     * Fills the command card role of a game: keeps the buttons and the grid.
     */
    private static final class GameCommands extends Widget implements CommandDisplay {
        private final @NotNull List<@NotNull CommandButton> buttons;

        private int columns;
        private int rows;

        private GameCommands() {
            this.buttons = new ArrayList<>();

            this.columns = 1;
            this.rows    = 1;
        }

        /**
         * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
         */
        @Override
        public @NotNull Widget getWidget() {
            return this;
        }

        /**
         * @return a copy of the shown buttons in the order they were set
         */
        @Override
        public @NotNull List<@NotNull CommandButton> getButtons() {
            return List.copyOf(this.buttons);
        }

        /**
         * Sets the shown buttons, whether or not they fit the grid.
         *
         * @param buttons the buttons; the ones without a cell in the order they take the free cells
         */
        @Override
        public void setButtons(@NotNull List<@NotNull CommandButton> buttons) {
            this.buttons.clear();
            this.buttons.addAll(buttons);
        }

        /**
         * @return the number of button cells: the grid's columns times its rows
         */
        @Override
        public int getCellCount() {
            return this.columns * this.rows;
        }

        /**
         * Sets the grid of the buttons, for example from the HUD layout; the buttons stay as they are.
         *
         * @param columns the number of button columns
         * @param rows    the number of button rows
         */
        @Override
        public void setGrid(int columns, int rows) {
            this.columns = columns;
            this.rows    = rows;
        }


        /**
         * Draws the widget itself, without its children.
         *
         * @param canvas the canvas that draws
         * @param theme  the theme
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    @Test
    void a_game_fills_the_hud_roles_with_parts_of_its_own_that_the_screen_works_and_the_layout_places() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Player player = session.getLocalPlayer();
        OrderAction move = new OrderAction(session.getGame(), new IssueOrderCommandType(COMMAND_ID), skirmish.getScenario().getMove(), true);
        EmptyFont font = new EmptyFont();
        List<String> chat = new ArrayList<>();
        Console console = new Console(new ConsoleCommandRegistry(1), chat::add, MESSAGE_LINES);
        GameMinimap replaced = new GameMinimap();
        GameMinimap minimap = new GameMinimap();
        GameResources resources = new GameResources();
        GameCommands commands = new GameCommands();
        MessagePanel messages = new MessagePanel(console, font);

        Assertions.assertNotNull(player);

        skirmish.runTicks(TICKS);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), font)) {
            HudLayer hud = screen.getHud();

            hud.setMinimapDisplay(replaced);
            hud.setMinimapDisplay(minimap);
            hud.setResourceDisplay(resources);
            hud.setCommandDisplay(commands);
            hud.setMessageDisplay(messages);

            Assertions.assertTrue(replaced.closed, "the HUD closes a part it replaces");
            Assertions.assertEquals(StandardHudLayout.COMMAND_COLUMNS * StandardHudLayout.COMMAND_ROWS, commands.getCellCount(),
                                    "the command display takes the layout's grid");
            Assertions.assertInstanceOf(SelectionPanel.class, hud.getSelectionDisplay(), "the roles the game leaves keep the engine parts");

            screen.setViewedPlayer(player, "Viewed");
            screen.setCommands(List.of(new CommandButton("Move", Key.M, move)), move);
            screen.update(UPDATE_MILLISECONDS);
            messages.addMessage("Hello.");
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            List<Widget> children = hud.getChildren();

            Assertions.assertSame(player, resources.getViewedPlayer());
            Assertions.assertEquals(List.of("Move"), commands.getButtons().stream().map(CommandButton::getLabel).toList());
            Assertions.assertEquals(UPDATE_MILLISECONDS, minimap.updatedMilliseconds, "the screen moves the minimap's time on");
            Assertions.assertEquals(List.of("Hello."), console.getLines());
            Assertions.assertEquals(0, resources.getY());
            Assertions.assertEquals(WIDTH, resources.getWidth(), "the resource display runs along the top");
            Assertions.assertEquals(StandardHudLayout.RESOURCE_BAR_HEIGHT, screen.getCamera().getViewInsetTop(), "the camera shows the free world");
            Assertions.assertEquals(StandardHudLayout.PANEL_HEIGHT, screen.getCamera().getViewInsetBottom());
            Assertions.assertEquals(0, screen.getCamera().getViewInsetLeft());
            Assertions.assertTrue(minimap.getWidth() > minimap.getHeight(), "the layout keeps the minimap's wider aspect");
            Assertions.assertTrue(commands.getWidth() > 0, "the command display has room");
            Assertions.assertEquals(StandardHudLayout.MESSAGE_MARGIN, messages.getX());
            Assertions.assertEquals(StandardHudLayout.RESOURCE_BAR_HEIGHT + StandardHudLayout.MESSAGE_MARGIN, messages.getY());
            Assertions.assertEquals(WIDTH - 2 * StandardHudLayout.MESSAGE_MARGIN, messages.getWidth(), "the messages cover the free world");
            Assertions.assertTrue(children.indexOf(resources) < children.indexOf(minimap), "the roles keep their drawing order");
            Assertions.assertTrue(children.indexOf(minimap) < children.indexOf(hud.getQueueRegion()));
            Assertions.assertTrue(children.indexOf(hud.getQueueRegion()) < children.indexOf(commands));
            Assertions.assertTrue(children.indexOf(commands) < children.indexOf(messages));
            Assertions.assertSame(minimap.target, screen.pick(minimap.getX() + 1, minimap.getY() + 1), "the screen picks targets on the minimap");
        }

        Assertions.assertTrue(minimap.closed, "closing the screen closes the HUD's parts");
    }

    @Test
    void parts_a_game_sets_later_get_the_command_buttons_and_the_viewed_player() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Player player = session.getLocalPlayer();
        OrderAction move = new OrderAction(session.getGame(), new IssueOrderCommandType(COMMAND_ID), skirmish.getScenario().getMove(), true);
        GameResources resources = new GameResources();
        GameCommands commands = new GameCommands();

        Assertions.assertNotNull(player);

        skirmish.runTicks(TICKS);

        Unit unit = view.getUnits().stream().filter(candidate -> candidate.getOwner() == player).findFirst().orElseThrow();

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, view, new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            screen.setCommandCardSource((owner, units, capacity) -> List.of(new CommandButton("Move", Key.M, move)), move);
            screen.getSelection().select(unit);
            screen.setViewedPlayer(player, "Viewed");
            screen.update(UPDATE_MILLISECONDS);
            screen.getHud().setCommandDisplay(commands);
            screen.getHud().setResourceDisplay(resources);
            screen.update(UPDATE_MILLISECONDS);

            Assertions.assertEquals(List.of("Move"), commands.getButtons().stream().map(CommandButton::getLabel).toList(),
                                    "a command display set later shows the source's buttons");
            Assertions.assertSame(player, resources.getViewedPlayer(), "a resource display set later shows the viewed player");
        }
    }
}
