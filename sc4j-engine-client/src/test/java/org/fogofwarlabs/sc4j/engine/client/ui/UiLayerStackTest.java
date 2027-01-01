package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests how a layer stack routes pointer, key, composition and file drop input through its layers, places them and draws them.
 */
final class UiLayerStackTest {
    private static final float LAYER_SIZE = 50;
    private static final float BUTTON_SIZE = 20;
    private static final float SURFACE_SIZE = 400;

    private static final float SPACE_WIDTH = 320;
    private static final float SPACE_HEIGHT = 240;
    private static final float SPACE_LEFT = 100;
    private static final float SPACE_TOP = 50;
    private static final float SPACE_SCALE = 2;

    private static final int TEXT_LIMIT = 8;
    /**
     * A composed Hangul syllable.
     */
    private static final @NotNull String COMPOSED = "\uD55C";

    /**
     * Counts the cancellations of a drag.
     */
    private static final class CountingDrag implements PointerDrag {
        private int cancelled;

        private CountingDrag() {
            this.cancelled = 0;
        }

        @Override
        public void move(float x, float y) {
        }

        @Override
        public boolean release(@NotNull InputEvent event) {
            return true;
        }

        @Override
        public void cancel() {
            this.cancelled++;
        }
    }

    /**
     * Counts its draws instead of drawing.
     */
    private static final class CountingLayer extends UiLayer {
        private int draws;

        private CountingLayer(@NotNull String name) {
            super(name, Theme.EMPTY, false);

            this.draws = 0;
        }

        @Override
        public void draw(@NotNull Canvas canvas) {
            this.draws++;
        }
    }

    /**
     * Counts the keys it takes and takes every one.
     */
    private static final class KeyLayer extends UiLayer {
        private int keys;

        private KeyLayer(@NotNull String name, boolean modal) {
            super(name, Theme.EMPTY, modal);

            this.keys = 0;
        }

        @Override
        public boolean handleKey(@NotNull UiKey key) {
            this.keys++;

            return true;
        }
    }

    /**
     * Handles its input itself: notes the type of every event it is handed, presses and releases its widgets and takes the pointer events only.
     */
    private static final class ProcedureLayer extends UiLayer {
        private final @NotNull List<InputEvent.Type> events;

        private ProcedureLayer(@NotNull String name, boolean modal) {
            super(name, Theme.EMPTY, modal);

            this.events = new ArrayList<>();
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            this.events.add(event.getType());

            if (event.getType() == InputEvent.Type.BUTTON_PRESSED) {
                this.pressAt(event.getX() - this.getX(), event.getY() - this.getY());
            } else if (event.getType() == InputEvent.Type.BUTTON_RELEASED) {
                this.release(event.getX() - this.getX(), event.getY() - this.getY());
            }

            return event.isPointerEvent();
        }
    }

    /**
     * Counts the pointer moves it is dragged by.
     */
    private static final class DraggedButton extends Button {
        private int drags;

        private DraggedButton(@NotNull String text) {
            super(text);

            this.drags = 0;
        }

        @Override
        protected void onDragged(float x, float y) {
            this.drags++;
        }
    }

    /**
     * Notes the releases and cancels of its presses.
     */
    private static final class RecordingButton extends Button {
        private final @NotNull List<String> events;

        private RecordingButton(@NotNull String text) {
            super(text);

            this.events = new ArrayList<>();
        }

        @Override
        protected boolean onReleased(float x, float y, boolean inside) {
            this.events.add(inside ? "released on" : "released off");

            return super.onReleased(x, y, inside);
        }

        @Override
        protected void onPressCancelled() {
            this.events.add("cancelled");
        }
    }

    /**
     * Counts the pointer moves that drag its press while the hover goes on to another layer.
     */
    private static final class HeldMoveLayer extends UiLayer {
        private int heldMoves;

        private HeldMoveLayer(@NotNull String name) {
            super(name, Theme.EMPTY, false);

            this.heldMoves = 0;
        }

        @Override
        protected void handleHeldMove(@NotNull InputEvent event) {
            this.heldMoves++;

            super.handleHeldMove(event);
        }
    }

    /**
     * Hovers every shown widget under the pointer, a disabled one too.
     */
    private static final class ShownHoverLayer extends UiLayer {
        private ShownHoverLayer(@NotNull String name) {
            super(name, Theme.EMPTY, false);
        }

        @Override
        public @Nullable Widget findHoverAt(float x, float y) {
            for (Widget widget : this.getChildren()) {
                if (widget.isVisible() && widget.contains(x - widget.getX(), y - widget.getY())) {
                    return widget;
                }
            }

            return null;
        }
    }

    /**
     * Keeps the files and folders dropped onto it and takes every press on it.
     */
    private static final class DropTarget extends Widget {
        private final @NotNull List<LocalFile> droppedFiles;
        private final @NotNull List<LocalFolder> droppedFolders;

        private DropTarget() {
            this.droppedFiles   = new ArrayList<>();
            this.droppedFolders = new ArrayList<>();
        }

        @Override
        public boolean isSolid() {
            return true;
        }

        @Override
        public boolean handleFilesDropped(@NotNull List<@NotNull LocalFile> files, @NotNull List<@NotNull LocalFolder> folders) {
            this.droppedFiles.addAll(files);
            this.droppedFolders.addAll(folders);

            return true;
        }

        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    private static @NotNull UiLayer createLayer(@NotNull String name, float left, float top, boolean modal, @NotNull List<String> activated) {
        return placeWithButton(new UiLayer(name, Theme.EMPTY, modal), name, left, top, activated);
    }

    private static <T extends UiLayer> @NotNull T placeWithButton(@NotNull T layer, @NotNull String name,
                                                                  float left, float top,
                                                                  @NotNull List<String> activated) {
        Button button = new Button(name);

        layer.setBounds(left, top, LAYER_SIZE, LAYER_SIZE);
        button.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        layer.add(button);
        layer.getController().bindAll().onActivated(widget -> activated.add(name));

        return layer;
    }

    private static void click(@NotNull UiLayerStack stack, float x, float y) {
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false));
        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
    }

    @Test
    void pointer_input_reaches_the_top_layer_with_a_widget_or_the_first_modal_one() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer screen = createLayer("screen", 0, 0, false, activated);
        UiLayer panel = createLayer("panel", 100, 0, false, activated);

        stack.push(screen);
        stack.push(panel);

        click(stack, 105, 5);
        click(stack, 5, 5);

        Assertions.assertEquals(List.of("panel", "screen"), activated);
        Assertions.assertFalse(stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 60, 60, false)));

        UiLayer popup = createLayer("popup", 200, 200, true, activated);

        stack.push(popup);

        click(stack, 5, 5);

        Assertions.assertEquals(List.of("panel", "screen"), activated, "the modal popup blocks the layers under it");
        Assertions.assertSame(popup, stack.findModal());
        Assertions.assertTrue(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, 0)), "a modal layer takes every key");

        click(stack, 205, 205);
        stack.handleInput(InputEvent.createPointerMoved(205, 205));

        Assertions.assertEquals(List.of("panel", "screen", "popup"), activated);
        Assertions.assertSame(popup.getChildren().getFirst(), popup.findHovered());
        Assertions.assertNull(screen.findHovered());

        stack.remove(popup);

        Assertions.assertSame(panel, stack.findTop());
        Assertions.assertNull(stack.findModal());
    }

    @Test
    void a_layer_with_its_own_input_procedure_takes_its_routed_events_in_its_space_and_keeps_its_modality() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        KeyLayer screen = placeWithButton(new KeyLayer("screen", false), "screen", 0, 0, activated);
        ProcedureLayer dialog = placeWithButton(new ProcedureLayer("dialog", false), "dialog", 0, 0, activated);
        ScaledUiSpace space = new ScaledUiSpace(SPACE_WIDTH, SPACE_HEIGHT);
        float dialogX = SPACE_LEFT + BUTTON_SIZE / 2 * SPACE_SCALE;
        float dialogY = SPACE_TOP + BUTTON_SIZE / 2 * SPACE_SCALE;

        space.setPlacement(SPACE_LEFT, SPACE_TOP, SPACE_SCALE, SPACE_SCALE);
        dialog.setSpace(space);

        stack.push(screen);
        stack.push(dialog);
        stack.place(SURFACE_SIZE, SURFACE_SIZE);

        click(stack, dialogX, dialogY);
        click(stack, BUTTON_SIZE / 2, BUTTON_SIZE / 2);

        Assertions.assertEquals(List.of("dialog", "screen"), activated, "the procedure presses in the dialog's space, the screen takes its own");
        Assertions.assertEquals(List.of(InputEvent.Type.BUTTON_PRESSED, InputEvent.Type.BUTTON_RELEASED), dialog.events);
        Assertions.assertTrue(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0)));
        Assertions.assertEquals(1, screen.keys, "a key the procedure leaves goes on to the layer under it");

        ProcedureLayer modal = new ProcedureLayer("modal", true);

        modal.setBounds(SURFACE_SIZE - LAYER_SIZE, SURFACE_SIZE - LAYER_SIZE, LAYER_SIZE, LAYER_SIZE);

        stack.push(modal);

        click(stack, BUTTON_SIZE / 2, BUTTON_SIZE / 2);

        Assertions.assertEquals(List.of("dialog", "screen"), activated, "the modal layer keeps the press from the layers under it");
        Assertions.assertTrue(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0)));
        Assertions.assertEquals(1, screen.keys, "the modal layer keeps the key from the layers under it");
        Assertions.assertEquals(List.of(InputEvent.Type.BUTTON_PRESSED, InputEvent.Type.BUTTON_RELEASED, InputEvent.Type.KEY_PRESSED), modal.events);
    }

    @Test
    void a_layer_hovers_by_its_own_hover_test_and_moves_the_hover_during_a_press_when_it_asks_to() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        ShownHoverLayer layer = new ShownHoverLayer("dialog");
        Button first = new Button("first");
        Button disabled = new Button("disabled");
        float firstX = BUTTON_SIZE / 2;
        float disabledX = BUTTON_SIZE + BUTTON_SIZE / 2;
        float y = BUTTON_SIZE / 2;

        layer.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        first.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        disabled.setBounds(BUTTON_SIZE, 0, BUTTON_SIZE, BUTTON_SIZE);
        disabled.setEnabled(false);
        layer.add(first);
        layer.add(disabled);
        layer.getController().bind(first).onActivated(widget -> activated.add("first"));
        layer.getController().bind(disabled).onActivated(widget -> activated.add("disabled"));

        stack.push(layer);

        stack.handleInput(InputEvent.createPointerMoved(disabledX, y));

        Assertions.assertSame(disabled, layer.findHovered(), "the disabled widget shows hover");
        Assertions.assertFalse(stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, disabledX, y, false)),
                               "a press there belongs to the scene");

        stack.handleInput(InputEvent.createPointerMoved(firstX, y));
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, firstX, y, false));
        stack.handleInput(InputEvent.createPointerMoved(disabledX, y));

        Assertions.assertSame(first, layer.findHovered(), "by default the hover stays during the press");

        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, disabledX, y));

        layer.setHoveringWhilePressed(true);

        stack.handleInput(InputEvent.createPointerMoved(firstX, y));
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, firstX, y, false));
        stack.handleInput(InputEvent.createPointerMoved(disabledX, y));

        Assertions.assertSame(disabled, layer.findHovered(), "the hover follows the pointer during the press");
        Assertions.assertSame(first, layer.findPressed(), "the press stays on its widget");

        stack.handleInput(InputEvent.createPointerMoved(firstX, y));

        Assertions.assertSame(first, layer.findHovered(), "the hover follows the pointer back to the pressed widget");

        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, firstX, y));

        Assertions.assertEquals(List.of("first"), activated, "only the release on the pressed widget activates it");
    }

    @Test
    void a_layer_that_lets_the_hover_go_on_keeps_its_press_while_the_layer_under_the_pointer_hovers() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer lower = createLayer("lower", 0, 0, false, activated);
        HeldMoveLayer upper = new HeldMoveLayer("upper");
        DraggedButton pressed = new DraggedButton("upper");
        Widget lowerButton = lower.getChildren().getFirst();
        float lowerX = BUTTON_SIZE / 2;
        float upperX = LAYER_SIZE * 2 + BUTTON_SIZE / 2;
        float y = BUTTON_SIZE / 2;

        upper.setBounds(LAYER_SIZE * 2, 0, LAYER_SIZE, LAYER_SIZE);
        pressed.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        upper.add(pressed);
        upper.getController().bindAll().onActivated(widget -> activated.add("upper"));

        stack.push(lower);
        stack.push(upper);

        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, upperX, y, false));
        stack.handleInput(InputEvent.createPointerMoved(lowerX, y));

        Assertions.assertSame(UiLayer.MoveRouting.PRESS_HOLDER, upper.getMoveRouting(), "the engine rule is the default");
        Assertions.assertEquals(1, pressed.drags);
        Assertions.assertEquals(0, upper.heldMoves, "the press holder takes the move through its input handling");
        Assertions.assertNull(lower.findHovered(), "the press holder takes the move");

        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, upperX, y));

        upper.setMoveRouting(UiLayer.MoveRouting.HOVER_UNDER_POINTER);
        upper.setHoveringWhilePressed(true);

        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, upperX, y, false));

        Assertions.assertTrue(stack.handleInput(InputEvent.createPointerMoved(lowerX, y)));
        Assertions.assertEquals(2, pressed.drags, "the press holder still drags its widget");
        Assertions.assertEquals(1, upper.heldMoves, "the press holder's own handling of a held move drags it");
        Assertions.assertSame(pressed, upper.findPressed());
        Assertions.assertSame(lowerButton, lower.findHovered(), "the hover goes on to the layer under the pointer");
        Assertions.assertNull(upper.findHovered());

        stack.handleInput(InputEvent.createPointerMoved(upperX, y));

        Assertions.assertSame(pressed, upper.findHovered(), "back over the holder, its hover follows the pointer");
        Assertions.assertNull(lower.findHovered());

        stack.handleInput(InputEvent.createPointerMoved(lowerX, y));
        stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, lowerX, y));

        Assertions.assertEquals(List.of("upper"), activated, "the release goes to the press holder and away from its widget activates nothing");
        Assertions.assertNull(upper.findPressed());
    }

    @Test
    void escape_that_no_widget_or_handler_takes_reaches_the_layers_below() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer screen = createLayer("screen", 0, 0, false, activated);
        UiLayer panel = createLayer("panel", 100, 0, false, activated);
        InputEvent escape = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, 0);

        stack.push(screen);
        stack.push(panel);

        Assertions.assertFalse(stack.handleInput(escape), "no layer uses it");

        screen.getController().onCancelled(() -> activated.add("cancelled"));

        Assertions.assertTrue(stack.handleInput(escape));
        Assertions.assertEquals(List.of("cancelled"), activated, "the layer below takes it");

        stack.push(createLayer("popup", 200, 200, true, activated));

        Assertions.assertTrue(stack.handleInput(escape), "a modal layer takes every key");
        Assertions.assertEquals(List.of("cancelled"), activated, "a modal layer keeps it from the layers below");
    }

    @Test
    void a_left_press_cancels_the_press_a_layer_still_holds_after_a_lost_release() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer lower = new UiLayer("lower", Theme.EMPTY, false);
        UiLayer upper = new UiLayer("upper", Theme.EMPTY, false);
        RecordingButton lowerButton = new RecordingButton("lower");
        RecordingButton upperButton = new RecordingButton("upper");
        float lowerX = BUTTON_SIZE / 2;
        float upperX = LAYER_SIZE * 2 + BUTTON_SIZE / 2;
        float y = BUTTON_SIZE / 2;
        float outside = SURFACE_SIZE - 1;

        lower.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        upper.setBounds(LAYER_SIZE * 2, 0, LAYER_SIZE, LAYER_SIZE);
        lowerButton.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        upperButton.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        lower.add(lowerButton);
        upper.add(upperButton);
        lower.getController().bindAll().onActivated(widget -> activated.add("lower"));

        stack.push(lower);
        stack.push(upper);

        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, upperX, y, false));
        stack.handleInput(InputEvent.createButtonPressed(PointerButton.RIGHT, 0, lowerX, y, false));

        Assertions.assertSame(upperButton, upper.findPressed(), "a press of another button keeps the held press");

        click(stack, lowerX, y);

        Assertions.assertEquals(List.of("cancelled"), upperButton.events, "the press whose release was lost ends as a cancel");
        Assertions.assertEquals(List.of("released on"), lowerButton.events, "the release goes to the widget the new press went to");
        Assertions.assertEquals(List.of("lower"), activated);
        Assertions.assertNull(upper.findPressed());

        stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, upperX, y, false));

        Assertions.assertFalse(stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, outside, outside, false)));
        Assertions.assertFalse(stack.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, outside, outside)),
                               "a press under the layers ends the held press, so its release goes on to the scene");
        Assertions.assertEquals(List.of("cancelled", "cancelled"), upperButton.events);
    }

    @Test
    void push_should_cancel_the_running_drag_for_a_modal_layer_and_place_the_layer() {
        UiLayerStack stack = new UiLayerStack();
        CountingDrag drag = new CountingDrag();
        UiLayer hud = createLayer("hud", 0, 0, false, new ArrayList<>());
        UiLayer popup = createLayer("popup", 0, 0, true, new ArrayList<>());

        hud.setPlacement(UiLayer.Placement.FILL);
        popup.setPlacement(UiLayer.Placement.CENTERED);
        popup.setMargin(BUTTON_SIZE);

        stack.place(SURFACE_SIZE, SURFACE_SIZE);
        stack.getPointerCapture().begin(drag);
        stack.push(hud);

        Assertions.assertEquals(0, drag.cancelled, "a layer that is not modal leaves the drag");
        Assertions.assertEquals(SURFACE_SIZE, hud.getWidth());

        stack.push(popup);

        Assertions.assertEquals(1, drag.cancelled);
        Assertions.assertEquals((SURFACE_SIZE - LAYER_SIZE) / 2, popup.getX());
        Assertions.assertEquals((int) (LAYER_SIZE + 2 * BUTTON_SIZE), stack.getMinimumWidth());
    }

    @Test
    void a_layer_of_its_own_space_takes_the_pointer_in_that_space_and_is_drawn_by_its_renderer() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        ScaledUiSpace space = new ScaledUiSpace(SPACE_WIDTH, SPACE_HEIGHT);
        CountingLayer dialog = placeWithButton(new CountingLayer("dialog"), "dialog", 0, 0, activated);
        Widget button = dialog.getChildren().getFirst();
        ImageCanvas canvas = new ImageCanvas((int) SURFACE_SIZE, (int) SURFACE_SIZE);
        float buttonX = (SPACE_WIDTH - LAYER_SIZE) / 2 + BUTTON_SIZE / 2;
        float buttonY = (SPACE_HEIGHT - LAYER_SIZE) / 2 + BUTTON_SIZE / 2;

        dialog.setPlacement(UiLayer.Placement.CENTERED);
        dialog.setSpace(space);
        space.setPlacement(SPACE_LEFT, SPACE_TOP, SPACE_SCALE, SPACE_SCALE);

        stack.place(SURFACE_SIZE, SURFACE_SIZE);
        stack.push(dialog);

        Assertions.assertEquals((SPACE_WIDTH - LAYER_SIZE) / 2, dialog.getX(), "the layer is centered in its space");
        Assertions.assertEquals(0, stack.getMinimumWidth(), "a layer of a space needs no room on the surface");
        Assertions.assertFalse(stack.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, buttonX, buttonY, false)),
                               "the surface point of the button's space position lies outside the layer");

        stack.handleInput(InputEvent.createPointerMoved(SPACE_LEFT + buttonX * SPACE_SCALE, SPACE_TOP + buttonY * SPACE_SCALE));

        Assertions.assertSame(button, dialog.findHovered(), "the hover is found in the layer's space");

        click(stack, SPACE_LEFT + buttonX * SPACE_SCALE, SPACE_TOP + buttonY * SPACE_SCALE);

        Assertions.assertEquals(List.of("dialog"), activated);

        stack.draw(canvas);

        Assertions.assertEquals(0, dialog.draws, "the surface's drawing leaves the layer to its renderer");

        stack.draw(canvas, space);
        stack.draw(canvas, new ScaledUiSpace(SPACE_WIDTH, SPACE_HEIGHT));

        Assertions.assertEquals(1, dialog.draws);
        Assertions.assertThrows(IllegalArgumentException.class, () -> space.setPlacement(0, 0, 0, 1));
    }

    @Test
    void the_composition_reaches_the_focused_text_input_and_a_modal_layer_keeps_only_what_it_shows() {
        UiLayerStack stack = new UiLayerStack();
        UiLayer form = new UiLayer("form", Theme.EMPTY, false);
        TextInput input = new TextInput(TEXT_LIMIT);
        InputEvent composed = InputEvent.createCompositionChanged(new TextComposition(COMPOSED, 0, 1, 1));

        form.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        input.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        form.add(input);

        stack.push(form);

        Assertions.assertFalse(stack.isTakingText());
        Assertions.assertFalse(stack.handleInput(composed), "no text input has the focus");

        form.setFocused(input);

        Assertions.assertTrue(stack.isTakingText());
        Assertions.assertTrue(stack.handleInput(composed));
        Assertions.assertEquals(COMPOSED, input.findComposition().getText());
        Assertions.assertTrue(stack.handleInput(InputEvent.createCompositionCommitted(COMPOSED)));
        Assertions.assertEquals(COMPOSED, input.getText());

        UiLayer modal = createLayer("modal", 0, 0, true, new ArrayList<>());

        stack.push(modal);

        Assertions.assertFalse(stack.isTakingText(), "the modal layer has no text input");
        Assertions.assertFalse(stack.handleInput(composed), "the modal layer shows no composition");
        Assertions.assertTrue(stack.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, 0)), "a modal layer takes every key");

        stack.remove(modal);

        Assertions.assertTrue(stack.handleInput(composed));

        form.setFocused(null);

        Assertions.assertNull(input.findComposition(), "losing the focus forgets the composition");
        Assertions.assertFalse(stack.isTakingText());
    }

    @Test
    void a_file_drop_goes_to_the_widget_under_the_pointer_like_a_press() {
        List<String> activated = new ArrayList<>();
        UiLayerStack stack = new UiLayerStack();
        UiLayer screen = createLayer("screen", 0, 0, false, activated);
        DropTarget target = new DropTarget();
        List<LocalFile> files = List.of(LocalFile.of(Path.of("game.rep")));
        List<LocalFolder> folders = List.of(LocalFolder.of(Path.of("maps")));

        target.setBounds(BUTTON_SIZE, BUTTON_SIZE, BUTTON_SIZE, BUTTON_SIZE);
        screen.add(target);

        stack.push(screen);

        Assertions.assertTrue(stack.handleInput(InputEvent.createFilesDropped(files, folders, BUTTON_SIZE + 1, BUTTON_SIZE + 1)));
        Assertions.assertEquals(files, target.droppedFiles);
        Assertions.assertEquals(folders, target.droppedFolders);
        Assertions.assertFalse(stack.handleInput(InputEvent.createFilesDropped(files, List.of(), 1, 1)), "a button takes no drop and is not solid");
        Assertions.assertFalse(stack.handleInput(InputEvent.createFilesDropped(files, List.of(), SURFACE_SIZE - 1, SURFACE_SIZE - 1)));
        Assertions.assertTrue(activated.isEmpty());
    }
}
