package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.animation.PauseTransition;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.fogofwarlabs.sc4j.launcher.app.PromptRequester;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Builds the content of the window of a question a mod asks: who asks, what it is about and the two buttons. It fills the window, whose title
 * bar shows the title. The refusing button has the focus and answers Enter and Escape. What the mod wrote lies in a scroll area of limited
 * height, so that the buttons are always on the screen.
 * <p>
 * No button and no key does anything before {@link #start} and for {@value #DELAY_MILLIS} milliseconds after it, since a click or key
 * meant for the game may still come. A key held down since then stays without effect until it is released.
 */
public final class QuestionDialog {
    private static final long DELAY_MILLIS = 700;

    private static final double WIDTH = 480;
    private static final double MAXIMUM_QUESTION_HEIGHT = 280;

    private static final @NotNull String STYLE_CLASS = "question-window";

    /**
     * Scrolls the question once it is taller than {@value #MAXIMUM_QUESTION_HEIGHT} pixels. A lower one is shown whole: its lines wrap at the
     * width of the window, which a plain scroll pane does not ask for.
     */
    private static final class QuestionArea extends ScrollPane {
        /**
         * Creates a {@link QuestionArea} instance.
         *
         * @param question the content
         */
        QuestionArea(@NotNull Region question) {
            super(question);

            this.setFitToWidth(true);
            this.setHbarPolicy(ScrollBarPolicy.NEVER);
            this.setMaxHeight(MAXIMUM_QUESTION_HEIGHT);
        }

        /**
         * @return the horizontal bias: the height follows the width
         */
        @Override
        public @NotNull Orientation getContentBias() {
            return Orientation.HORIZONTAL;
        }

        /**
         * Computes the height of the whole question at a width.
         *
         * @param width the width in pixels
         * @return the preferred height in pixels
         */
        @Override
        protected double computePrefHeight(double width) {
            return this.snapSizeY(((Region) this.getContent()).prefHeight(width)) + this.snappedTopInset() + this.snappedBottomInset();
        }
    }


    private final @NotNull String title;
    private final @NotNull Button refuse;
    private final @NotNull Button accept;
    private final @NotNull VBox root;

    private final @NotNull Set<@NotNull KeyCode> heldKeys;
    private boolean ready;

    /**
     * Creates a {@link QuestionDialog} instance.
     *
     * @param title     the title of the window
     * @param requester the mod that asks
     * @param question  what the question is about, which may be long
     * @param below     what stays visible under it
     * @param refuse    the button that refuses
     * @param accept    the button that accepts
     */
    public QuestionDialog(@NotNull String title, @NotNull PromptRequester requester, @NotNull Region question, @NotNull List<@NotNull Node> below,
                          @NotNull Button refuse, @NotNull Button accept) {
        VBox body = PanelUtils.createPanelBody(PromptViewUtils.createRequester(requester), new QuestionArea(question));
        HBox footer = PanelUtils.createPanelFooter(LayoutUtils.createGrowingSpacer(), refuse, accept);

        this.title  = title;
        this.refuse = refuse;
        this.accept = accept;
        this.root   = new VBox(body, footer);

        this.heldKeys = EnumSet.noneOf(KeyCode.class);
        this.ready    = false;

        body.getChildren().addAll(below);
        VBox.setVgrow(body, Priority.ALWAYS);

        this.root.setPrefWidth(WIDTH);
        this.root.getStyleClass().add(STYLE_CLASS);

        refuse.setCancelButton(true);
        refuse.setDisable(true);
        accept.setDisable(true);

        // A key arrives here when the focused control does not use it.
        this.root.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                event.consume();
                refuse.fire();
            }
        });

        // The filters of the scene see every key and click before the controls do.
        this.root.sceneProperty().addListener((property, before, scene) -> {
            if (scene != null) {
                scene.addEventFilter(KeyEvent.ANY, this::filterKey);
                scene.addEventFilter(MouseEvent.ANY, this::filterClick);
            }
        });
    }

    /**
     * @return the title of the window
     */
    public @NotNull String getTitle() {
        return this.title;
    }

    /**
     * @return the content that fills the window
     */
    public @NotNull VBox getRoot() {
        return this.root;
    }

    /**
     * @return {@code true} if the buttons and keys work, {@code false} otherwise
     */
    public boolean isReady() {
        return this.ready;
    }

    /**
     * Starts the delay, after which the buttons and keys work. Called when the window is on the screen.
     */
    public void start() {
        PauseTransition delay = new PauseTransition(Duration.millis(DELAY_MILLIS));

        delay.setOnFinished(event -> {
            this.ready = true;
            this.refuse.setDisable(false);
            this.accept.setDisable(false);
            this.refuse.requestFocus();
        });
        delay.play();
    }

    private void filterKey(@NotNull KeyEvent event) {
        KeyCode code = event.getCode();

        if (event.getEventType() == KeyEvent.KEY_RELEASED) {
            if (this.heldKeys.remove(code) || !this.ready) {
                event.consume();
            }

            return;
        }

        if (!this.ready && event.getEventType() == KeyEvent.KEY_PRESSED) {
            this.heldKeys.add(code);
        }

        if (!this.ready || this.heldKeys.contains(code)) {
            event.consume();
        }
    }

    private void filterClick(@NotNull MouseEvent event) {
        if (!this.ready && (event.getEventType() == MouseEvent.MOUSE_PRESSED || event.getEventType() == MouseEvent.MOUSE_RELEASED ||
                            event.getEventType() == MouseEvent.MOUSE_CLICKED)) {
            event.consume();
        }
    }
}
