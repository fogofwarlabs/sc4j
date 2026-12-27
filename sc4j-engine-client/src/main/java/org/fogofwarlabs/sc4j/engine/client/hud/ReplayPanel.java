package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.ReplayEnd;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shows the playback of a replay in a HUD rectangle and controls its {@link ReplayPlayer}: the engine default {@link ReplayControls}. Positions
 * are positions of its layer.
 * <p>
 * The top line shows the game time reached and the replay's end time at the left and the speed, paused or end status at the right; a replay
 * whose inputs decide its end shows the time reached as its end time. A left press on the progress bar below seeks there, not before the
 * playback's tick when it plays forward only. A row of toolkit {@link Button}s pauses or plays, slows down, speeds up through the steps of the
 * playback's {@link SimulationPacer} and follows the next player, whose name the last button shows. The hosting {@link Viewer} seeks and chooses
 * the followed player. The panel draws no box of its own.
 */
public final class ReplayPanel extends Container implements ReplayControls {
    /**
     * The label of the slower button when its text ({@link HudText#REPLAY_SLOWER}) does not fit it.
     */
    public static final @NotNull String SLOWER_SHORT_LABEL = "-";
    /**
     * The label of the faster button when its text ({@link HudText#REPLAY_FASTER}) does not fit it.
     */
    public static final @NotNull String FASTER_SHORT_LABEL = "+";
    /**
     * The number of buttons in the panel's row: pause, slower, faster and the player.
     */
    public static final int BUTTON_COUNT = 4;
    /**
     * The index of the pause button in the row.
     */
    public static final int PAUSE_BUTTON = 0;
    /**
     * The index of the slower button in the row.
     */
    public static final int SLOWER_BUTTON = 1;
    /**
     * The index of the faster button in the row.
     */
    public static final int FASTER_BUTTON = 2;
    /**
     * The index of the player button in the row.
     */
    public static final int PLAYER_BUTTON = 3;
    /**
     * The value of a position that is no button.
     */
    public static final int NO_BUTTON = -1;
    /**
     * The distance of the texts, the bar and the buttons from the panel's edges.
     */
    public static final @NotNull StyleKey<Float> PADDING = StyleKey.of("hud-replay-panel-padding", 6f);
    /**
     * The distance between the time line and the bar, and between two buttons; a press this near the bar still seeks.
     */
    public static final @NotNull StyleKey<Float> GAP = StyleKey.of("hud-replay-panel-gap", 4f);
    /**
     * The distance of a button's label from the button's edges.
     */
    public static final @NotNull StyleKey<Float> BUTTON_MARGIN = StyleKey.of("hud-replay-panel-button-margin", 4f);

    private static final float BAR_HEIGHT = 8;
    private static final @NotNull String TIME_SEPARATOR = " / ";

    /**
     * Does what a {@link ReplayPanel} asks of the replay viewer that hosts it.
     */
    public interface Viewer {
        /**
         * Seeks the playback to a tick, at once ({@link ReplayPlayer#seek}) or over the next updates ({@link ReplayPlayer#requestSeek}), and
         * reports a failed seek.
         *
         * @param tick the tick, within the replay
         */
        void seek(int tick);

        /**
         * @return the shown name of the player the viewer follows
         */
        @NotNull String getViewedPlayerName();

        /**
         * Follows the next player.
         */
        void viewNextPlayer();
    }


    private final @NotNull ReplayPlayer player;
    private final @NotNull Viewer viewer;
    private final @NotNull Font font;
    private final @NotNull HudTexts texts;
    private final @NotNull TickRate tickRate;

    private final @NotNull StringBuilder text;

    private final @NotNull List<@NotNull Button> buttons;

    private @Nullable Locale shownLocale;
    private int shownSpeed;
    private @NotNull String speedText;

    /**
     * Creates a {@link ReplayPanel} instance with its row of buttons.
     *
     * @param player the player of the replay the panel shows, pauses and speeds up or slows down
     * @param viewer the viewer that hosts the panel
     * @param font   the font of the texts
     * @param texts  the engine texts of the run's locale
     */
    // The buttons' listeners call back into the panel only on input, after construction.
    @SuppressWarnings("this-escape")
    public ReplayPanel(@NotNull ReplayPlayer player, @NotNull Viewer viewer, @NotNull Font font, @NotNull HudTexts texts) {
        this.player   = player;
        this.viewer   = viewer;
        this.font     = font;
        this.texts    = texts;
        this.tickRate = player.getSimulation().getGame().getDefinition().getTickRate();

        this.text = new StringBuilder();

        this.buttons = new ArrayList<>(BUTTON_COUNT);

        this.shownLocale = null;
        this.shownSpeed  = 0;
        this.speedText   = "";

        for (int index = 0; index < BUTTON_COUNT; index++) {
            Button button = new Button("");
            int pressed = index;

            button.setStyleKey(HudStyles.BUTTON);
            button.setTextAlignment(TextAlignment.CENTER);
            button.setPressActivated(true);
            button.setListener((ignored, modifiers) -> this.press(pressed));
            this.buttons.add(button);
            this.add(button);
        }
    }

    /**
     * @return the widget that shows the part in the HUD layer: the panel itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return the replay player the panel shows and controls
     */
    @Override
    public @NotNull ReplayPlayer getPlayer() {
        return this.player;
    }

    /**
     * @return {@code true} always: every press on the panel belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }

    /**
     * @return {@code true} always: a left press on the bar seeks
     */
    @Override
    public boolean isPressable() {
        return true;
    }


    /**
     * Finds the button at a position of the layer.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the button's index ({@link #PAUSE_BUTTON} to {@link #PLAYER_BUTTON}), or {@link #NO_BUTTON}
     */
    public int findButtonAt(float x, float y) {
        List<Widget> buttons = this.getChildren();

        this.placeButtons();

        for (int index = 0; index < buttons.size(); index++) {
            if (buttons.get(index).isAt(x, y)) {
                return index;
            }
        }

        return NO_BUTTON;
    }

    /**
     * Finds the tick under a position of the layer on the progress bar.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the tick the bar shows there, not before the playback's tick when it plays forward only, or {@code -1} if the position is off the bar
     */
    public int findTickAt(float x, float y) {
        Theme theme = this.getTheme();
        float padding = theme.getSize(PADDING);
        float gap = theme.getSize(GAP);
        float left = this.getLeft() + padding;
        float width = Math.max(this.getWidth() - 2 * padding, 1);
        float top = this.getTop() + this.getBarTop();

        if (x < left || x >= left + width || y < top - gap || y >= top + BAR_HEIGHT + gap) {
            return -1;
        }

        int endTick = this.getShownEndTick();
        int earliest = this.player.canSeekBack() ? 0 : this.player.getTick();

        return Math.clamp(Math.round((x - left) / width * endTick), Math.min(earliest, endTick), endTick);
    }

    /**
     * Called after the bounds changed: places the row of buttons.
     */
    @Override
    protected void onBoundsChanged() {
        this.placeButtons();
    }

    /**
     * Called when a left press goes to the panel beside its buttons: a press on the bar seeks there.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the press activates nothing
     */
    @Override
    protected boolean onPressed(float x, float y) {
        int tick = this.findTickAt(x + this.getLeft(), y + this.getTop());

        if (tick >= 0) {
            this.viewer.seek(tick);
        }

        return false;
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the press acted already.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code false} always
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        return false;
    }

    /**
     * Draws the widget itself: the time line and the progress bar, and sets the button labels; the buttons draw over it.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        SimulationPacer pacer = this.player.getPacer();
        int tick = this.player.getTick();
        int endTick = this.getShownEndTick();
        float padding = theme.getSize(PADDING);
        float left = x + padding;
        float right = x + this.getWidth() - padding;
        float top = y + padding;

        canvas.setClip((int) x, (int) y, (int) Math.ceil(this.getWidth()), (int) Math.ceil(this.getHeight()));
        this.text.setLength(0);
        this.text.append(GameTimeUtils.format(tick, this.tickRate)).append(TIME_SEPARATOR).append(GameTimeUtils.format(endTick, this.tickRate));
        this.font.draw(canvas, this.text, left, top, theme.getColor(HudStyles.TEXT_COLOR));

        String status;

        if (this.player.isPaused()) {
            status = this.texts.get(HudText.REPLAY_PAUSED);
        } else if (this.player.isFinished()) {
            status = this.texts.get(HudText.REPLAY_END);
        } else {
            status = this.findSpeedText(pacer.getSpeed());
        }

        this.font.draw(canvas, status, right - this.font.measure(status), top, theme.getColor(HudStyles.STAT_COLOR));
        theme.get(HudStyles.STATUS_BAR).draw(canvas, left, y + this.getBarTop(), right - left, BAR_HEIGHT,
                                             tick, Math.max(endTick, 1), theme.getColor(HudStyles.PROGRESS_COLOR));
        canvas.setClip(0, 0, -1, -1);

        this.placeButtons();
        this.updateLabels();
    }

    /**
     * Returns the text of a speed, formatted again only when the speed or the locale of the texts changed since the last call.
     *
     * @param speed the speed
     * @return the speed text
     */
    private @NotNull String findSpeedText(int speed) {
        Locale locale = this.texts.getLocale();

        if (speed != this.shownSpeed || locale != this.shownLocale) {
            this.shownLocale = locale;
            this.shownSpeed  = speed;
            this.speedText   = this.texts.format(HudText.REPLAY_SPEED, speed);
        }

        return this.speedText;
    }

    private void press(int button) {
        SimulationPacer pacer = this.player.getPacer();

        switch (button) {
            case PAUSE_BUTTON -> this.player.setPaused(!this.player.isPaused());
            case SLOWER_BUTTON -> pacer.decreaseSpeed();
            case FASTER_BUTTON -> pacer.increaseSpeed();
            default -> this.viewer.viewNextPlayer();
        }
    }

    private void updateLabels() {
        List<Button> shown = this.buttons;
        float buttonWidth = this.getButtonWidth();
        String slower = this.texts.get(HudText.REPLAY_SLOWER);
        String faster = this.texts.get(HudText.REPLAY_FASTER);
        float margins = 2 * this.getTheme().getSize(BUTTON_MARGIN);
        boolean slowerWide = this.font.measure(slower) + margins <= buttonWidth;
        boolean fasterWide = this.font.measure(faster) + margins <= buttonWidth;

        shown.get(PAUSE_BUTTON).setText(this.texts.get(this.player.isPaused() ? HudText.REPLAY_PLAY : HudText.REPLAY_PAUSE));
        shown.get(SLOWER_BUTTON).setText(slowerWide ? slower : SLOWER_SHORT_LABEL);
        shown.get(FASTER_BUTTON).setText(fasterWide ? faster : FASTER_SHORT_LABEL);
        shown.get(PLAYER_BUTTON).setText(this.viewer.getViewedPlayerName());
    }

    private void placeButtons() {
        Theme theme = this.getTheme();
        List<Widget> buttons = this.getChildren();
        float padding = theme.getSize(PADDING);
        float gap = theme.getSize(GAP);
        float buttonTop = this.getButtonTop();
        float buttonWidth = this.getButtonWidth();
        float buttonHeight = this.getButtonHeight();

        for (int index = 0; index < buttons.size(); index++) {
            buttons.get(index).setBounds(padding + index * (buttonWidth + gap), buttonTop, buttonWidth, buttonHeight);
        }
    }

    /**
     * Returns the end tick the panel shows.
     *
     * @return the replay's end tick, or the playback's tick while the inputs decide the end
     */
    private int getShownEndTick() {
        int endTick = this.player.getEndTick();

        return endTick != ReplayEnd.UNKNOWN_TICK ? endTick : this.player.getTick();
    }

    private float getBarTop() {
        Theme theme = this.getTheme();

        return theme.getSize(PADDING) + this.font.getLineHeight() + theme.getSize(GAP);
    }

    private float getButtonTop() {
        return this.getBarTop() + BAR_HEIGHT + this.getTheme().getSize(PADDING);
    }

    private float getButtonHeight() {
        Theme theme = this.getTheme();
        float labelHeight = this.font.getLineHeight() + 2 * theme.getSize(BUTTON_MARGIN);

        return Math.max(Math.min(labelHeight, this.getHeight() - theme.getSize(PADDING) - this.getButtonTop()), 0);
    }

    private float getButtonWidth() {
        Theme theme = this.getTheme();

        return Math.max((this.getWidth() - 2 * theme.getSize(PADDING) - (BUTTON_COUNT - 1) * theme.getSize(GAP)) / BUTTON_COUNT, 0);
    }
}
