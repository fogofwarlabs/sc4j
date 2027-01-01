package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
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
 * Tests that the engine command card places buttons in their cells with the player's icon team colour, refuses buttons that do not fit, runs
 * enabled buttons by their hotkeys, shows a button's description in its tooltip and shows the buttons of its open page until the page closes.
 */
final class CommandCardTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int LINE_HEIGHT = 10;
    private static final int TICKS = 8;
    private static final int SMALL_GRID = 2;
    private static final int OUTSIDE = 5;
    private static final int SPAN_COLOR = 0x20C020FF;

    /**
     * Measures nothing and keeps the drawn texts.
     */
    private static final class EmptyFont implements Font {
        private final @NotNull List<@NotNull String> drawnTexts;

        private EmptyFont() {
            this.drawnTexts = new ArrayList<>();
        }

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
            this.drawnTexts.add(text.toString());

            return x;
        }
    }

    /**
     * Counts its runs and keeps whether the last one queued; it waits for no target.
     */
    private static final class CountingAction implements CommandAction {
        private int runs;
        private boolean queued;

        private CountingAction() {
            this.runs   = 0;
            this.queued = false;
        }

        /**
         * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
         */
        @Override
        public boolean isTargeted() {
            return false;
        }

        /**
         * Submits the action's commands. A targeted action stays the pending action of the issuer's
         * {@link org.fogofwarlabs.sc4j.engine.client.command.TargetingMode} while it is issued; if it refuses the target, it keeps waiting for
         * another.
         *
         * @param issuer the issuer with the local player, the selection and the command sink
         * @param target the target the player pointed at, or {@code null} for an action without a target
         * @param queued whether the commands queue after the units' current orders
         * @return {@code true} if the action took the target or ran without one, {@code false} if it refused the target
         */
        @Override
        public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
            this.runs++;
            this.queued = queued;

            return true;
        }
    }

    /**
     * Waits for a target and takes any target.
     */
    private static final class TargetedAction implements CommandAction {
        /**
         * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
         */
        @Override
        public boolean isTargeted() {
            return true;
        }

        /**
         * Submits the action's commands. A targeted action stays the pending action of the issuer's
         * {@link org.fogofwarlabs.sc4j.engine.client.command.TargetingMode} while it is issued; if it refuses the target, it keeps waiting for
         * another.
         *
         * @param issuer the issuer with the local player, the selection and the command sink
         * @param target the target the player pointed at, or {@code null} for an action without a target
         * @param queued whether the commands queue after the units' current orders
         * @return {@code true} if the action took the target or ran without one, {@code false} if it refused the target
         */
        @Override
        public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
            return true;
        }
    }

    /**
     * Counts its runs and is always refused.
     */
    private static final class RefusedAction implements CommandAction {
        private int runs;

        private RefusedAction() {
            this.runs = 0;
        }

        /**
         * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
         */
        @Override
        public boolean isTargeted() {
            return false;
        }

        /**
         * Submits the action's commands. A targeted action stays the pending action of the issuer's
         * {@link org.fogofwarlabs.sc4j.engine.client.command.TargetingMode} while it is issued; if it refuses the target, it keeps waiting for
         * another.
         *
         * @param issuer the issuer with the local player, the selection and the command sink
         * @param target the target the player pointed at, or {@code null} for an action without a target
         * @param queued whether the commands queue after the units' current orders
         * @return {@code true} if the action took the target or ran without one, {@code false} if it refused the target
         */
        @Override
        public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
            this.runs++;

            return true;
        }

        /**
         * Finds why the action cannot run for the issuer's player and selection.
         *
         * @param issuer the issuer with the local player and the selection
         * @return {@link ActionVerdict#UNSUPPORTED} always
         */
        @Override
        public @NotNull ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
            return ActionVerdict.UNSUPPORTED;
        }
    }

    /**
     * Creates a build button on the root page and, on the build page, a targeted wall button, a greyed stop button with Escape and a back
     * button; it keeps the last page it was asked for.
     */
    private static final class PagedSource implements CommandCardSource {
        private final @NotNull CommandPage build;

        private final @NotNull CommandAction open;
        private final @NotNull CommandAction back;
        private final @NotNull CommandAction wall;
        private final @NotNull RefusedAction stop;

        private @Nullable CommandPage asked;

        private PagedSource(@NotNull CommandDisplay card) {
            this.build = new CommandPage();

            this.open = new OpenPageAction(card, this.build);
            this.back = new OpenPageAction(card, CommandPage.ROOT);
            this.wall = new TargetedAction();
            this.stop = new RefusedAction();

            this.asked = null;
        }

        /**
         * Creates the buttons for a selection.
         *
         * @param player    the local player
         * @param selection the selected units in selection order, not empty
         * @param capacity  the number of cells of the command card, the maximum button count
         * @return the buttons; a button without a cell takes the next free cell row by row
         */
        @Override
        public @NotNull List<@NotNull CommandButton> createButtons(@NotNull Player player, @NotNull List<@NotNull Unit> selection, int capacity) {
            return List.of(new CommandButton.Builder("Build", this.open).setHotkey(Hotkey.of(Key.B)).build());
        }

        /**
         * Creates the buttons for a selection and the card's open page.
         *
         * @param player    the local player
         * @param selection the selected units in selection order, not empty
         * @param capacity  the number of cells of the command card, the maximum button count
         * @param page      the card's open page, {@link CommandPage#ROOT} while no other page is open
         * @return the buttons; a button without a cell takes the next free cell row by row
         */
        @Override
        public @NotNull List<@NotNull CommandButton> createButtons(@NotNull Player player, @NotNull List<@NotNull Unit> selection, int capacity,
                                                                   @NotNull CommandPage page) {
            this.asked = page;

            if (page != this.build) {
                return this.createButtons(player, selection, capacity);
            }

            return List.of(
                    new CommandButton.Builder("Wall", this.wall).setHotkey(Hotkey.of(Key.W)).build(),
                    new CommandButton.Builder("Stop", this.stop).setHotkey(Hotkey.of(Key.ESCAPE)).build(),
                    new CommandButton.Builder("Back", this.back).setHotkey(Hotkey.of(Key.V)).build()
            );
        }
    }

    private static @NotNull List<@NotNull String> findLabels(@NotNull CommandCard card) {
        return card.getButtons().stream().map(CommandButton::getLabel).toList();
    }

    private static void press(@NotNull GameScreen screen, @NotNull Key key, int character, int modifiers) {
        screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, character, modifiers));
        screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, character, modifiers));
    }

    @Test
    void the_card_shows_buttons_in_their_cells_and_runs_the_enabled_ones_by_their_hotkeys() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Player player = session.findLocalPlayer();
        CountingAction placed = new CountingAction();
        CountingAction flowing = new CountingAction();
        CountingAction disabled = new CountingAction();

        Assertions.assertNotNull(player);

        skirmish.runTicks(TICKS);

        Unit unit = view.getUnits().stream().filter(candidate -> candidate.findOwner() == player).findFirst().orElseThrow();

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, view, new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());

            screen.getSelection().select(unit);
            screen.setCommands(List.of(
                    new CommandButton.Builder("Placed", placed).setHotkey(Hotkey.ofCharacter('q', 0)).setCell(2, 0).build(),
                    new CommandButton.Builder("Flowing", flowing).setHotkey(Hotkey.of(Key.W)).build(),
                    new CommandButton.Builder("Disabled", disabled).setHotkey(Hotkey.of(Key.E)).setCell(1, 2).setEnabled(false).build()
            ), null);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            List<Widget> widgets = card.getChildren();

            Assertions.assertTrue(widgets.get(0).getX() > widgets.get(1).getX(), "the placed button shows in the third column");
            Assertions.assertEquals(widgets.get(0).getY(), widgets.get(1).getY(), "the flowing button takes the first free cell");
            Assertions.assertTrue(widgets.get(2).getY() > widgets.get(0).getY(), "the disabled button shows in the third row");
            Assertions.assertTrue(widgets.get(2).getX() > widgets.get(1).getX() && widgets.get(2).getX() < widgets.get(0).getX());
            Assertions.assertEquals(view.getPlayerView(player).getColor(), ((Button) widgets.get(1)).getIconTeamColor(),
                                    "the icons show the team colour of the issuer's player");

            press(screen, Key.Q, 'q', 0);
            press(screen, Key.A, 'q', 0);
            press(screen, Key.W, 'w', KeyModifier.SHIFT.getMask());
            press(screen, Key.E, 'e', 0);

            Assertions.assertEquals(2, placed.runs, "the character hotkey follows the layout");
            Assertions.assertEquals(1, flowing.runs);
            Assertions.assertTrue(flowing.queued, "Shift queues the hotkey's action");
            Assertions.assertEquals(0, disabled.runs, "a disabled button does not bind its hotkey");
        }
    }

    @Test
    void the_tooltip_of_the_hovered_button_shows_its_description_under_the_label() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        EmptyFont font = new EmptyFont();
        StyledText description = new StyledText.Builder().append("Stops ").append("ground units", SPAN_COLOR).build();
        CommandButton button = new CommandButton.Builder("Wall", new CountingAction()).setDescription(description).build();

        Assertions.assertSame(description, button.findDescription());
        Assertions.assertNull(new CommandButton.Builder("Wall", new CountingAction()).build().findDescription());

        try (GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), font)) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());

            screen.setCommands(List.of(button), null);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertFalse(font.drawnTexts.contains("ground units"), "the card shows the description only in the tooltip");

            Widget widget = card.getChildren().getFirst();

            screen.handleInput(InputEvent.createPointerMoved(card.getX() + widget.getX() + 1, card.getY() + widget.getY() + 1));
            font.drawnTexts.clear();
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            int line = font.drawnTexts.indexOf("Stops ");

            Assertions.assertTrue(line > 0, "the tooltip shows the description");
            Assertions.assertEquals(List.of("Wall", "Stops ", "ground units"), font.drawnTexts.subList(line - 1, line + 2));
        }
    }

    @Test
    void new_buttons_keep_the_hover_of_the_cell_under_a_resting_pointer() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        EmptyFont font = new EmptyFont();
        CountingAction action = new CountingAction();
        CommandButton first = new CommandButton.Builder("Wall", action).setCell(1, 0).setDescription(StyledText.of("Ready in 10 s")).build();
        CommandButton second = new CommandButton.Builder("Wall", action).setCell(1, 0).setDescription(StyledText.of("Ready in 9 s")).build();
        CommandButton other = new CommandButton.Builder("Gate", new CountingAction()).setCell(0, 0).build();

        try (GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), font)) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());

            screen.setCommands(List.of(first), null);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Widget widget = card.getChildren().getFirst();
            float x = card.getX() + widget.getX() + 1;
            float y = card.getY() + widget.getY() + 1;

            screen.handleInput(InputEvent.createPointerMoved(x, y));
            screen.setCommands(List.of(other, second), null);
            font.drawnTexts.clear();
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertTrue(font.drawnTexts.contains("Ready in 9 s"), "the tooltip shows the new description");
            Assertions.assertSame(second, card.findButtonAt(x, y));

            screen.setCommands(List.of(other), null);

            Assertions.assertFalse(card.getChildren().getFirst().isHovered(), "a cell without button hovers nothing");
        }
    }

    @Test
    void set_buttons_should_refuse_buttons_that_do_not_fit_and_set_grid_should_drop_them() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        CountingAction action = new CountingAction();

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());
            CommandButton corner = new CommandButton.Builder("Corner", action).setCell(2, 2).build();

            Assertions.assertThrows(IllegalArgumentException.class, () -> card.setButtons(List.of(corner, corner)), "two buttons in one cell");
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> card.setButtons(List.of(new CommandButton.Builder("Outside", action).setCell(OUTSIDE, 0).build())));
            Assertions.assertThrows(IllegalArgumentException.class, () -> new CommandButton.Builder("Negative", action).setCell(-1, 0));

            card.setButtons(List.of(corner, new CommandButton("Free", null, action)));
            card.setGrid(SMALL_GRID, SMALL_GRID);

            Assertions.assertTrue(card.getButtons().isEmpty(), "the corner button does not fit the smaller grid");

            card.setButtons(List.of(new CommandButton("Free", null, action)));
            card.setGrid(SMALL_GRID + 1, SMALL_GRID + 1);

            Assertions.assertEquals(1, card.getButtons().size());
            Assertions.assertEquals(CommandButton.NO_CELL, card.getButtons().getFirst().getColumn());
        }
    }

    @Test
    void the_card_shows_the_buttons_of_the_page_a_button_opens_until_back_closes_it() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Player player = session.findLocalPlayer();

        Assertions.assertNotNull(player);

        skirmish.runTicks(TICKS);

        Unit unit = view.getUnits().stream().filter(candidate -> candidate.findOwner() == player).findFirst().orElseThrow();

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, view, new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());
            PagedSource source = new PagedSource(card);

            screen.getSelection().select(unit);
            screen.setCommandCardSource(source, null);
            screen.update(1);

            Assertions.assertSame(CommandPage.ROOT, card.getPage(), "the card starts on the root page");
            Assertions.assertSame(CommandPage.ROOT, source.asked);
            Assertions.assertEquals(List.of("Build"), findLabels(card));

            press(screen, Key.B, 'b', 0);
            screen.update(1);

            Assertions.assertSame(source.build, card.getPage());
            Assertions.assertSame(source.build, source.asked, "the source creates the buttons of the open page");
            Assertions.assertEquals(List.of("Wall", "Stop", "Back"), findLabels(card));

            press(screen, Key.V, 'v', 0);
            screen.update(1);

            Assertions.assertSame(CommandPage.ROOT, card.getPage(), "back opens the root page");
            Assertions.assertEquals(List.of("Build"), findLabels(card));
            Assertions.assertFalse(card.closePage(), "no page is open");
        }
    }

    @Test
    void the_card_closes_its_page_on_a_selection_change_the_end_of_a_target_pick_escape_and_a_new_source() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Player player = session.findLocalPlayer();

        Assertions.assertNotNull(player);

        skirmish.runTicks(TICKS);

        Unit unit = view.getUnits().stream().filter(candidate -> candidate.findOwner() == player).findFirst().orElseThrow();

        try (GameScreen screen = SkirmishSessionScenario.createScreen(session, view, new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());
            PagedSource source = new PagedSource(card);

            screen.getSelection().select(unit);
            screen.setCommandCardSource(source, null);
            screen.update(1);
            press(screen, Key.B, 'b', 0);
            screen.update(1);
            screen.getSelection().select(unit);
            screen.update(1);

            Assertions.assertSame(CommandPage.ROOT, card.getPage(), "a selection change closes the page");
            Assertions.assertEquals(List.of("Build"), findLabels(card));

            press(screen, Key.B, 'b', 0);
            screen.update(1);
            press(screen, Key.W, 'w', 0);
            screen.update(1);

            Assertions.assertSame(source.wall, screen.getIssuer().findPendingAction());
            Assertions.assertSame(source.build, card.getPage(), "the page stays open while its action waits for the target");

            press(screen, Key.ESCAPE, 0, 0);

            Assertions.assertNull(screen.getIssuer().findPendingAction(), "Escape first drops the waiting action");

            screen.update(1);

            Assertions.assertSame(CommandPage.ROOT, card.getPage(), "the end of the target pick closes the page");

            press(screen, Key.B, 'b', 0);
            screen.update(1);
            press(screen, Key.ESCAPE, 0, 0);

            Assertions.assertSame(CommandPage.ROOT, card.getPage(), "Escape closes the page though its Escape button is greyed");
            Assertions.assertEquals(0, source.stop.runs);

            press(screen, Key.B, 'b', 0);
            screen.update(1);
            screen.setCommandCardSource(source, null);

            Assertions.assertSame(CommandPage.ROOT, card.getPage(), "setting a source closes the page");
        }
    }
}
