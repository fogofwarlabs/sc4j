package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingState;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.SessionStatus;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Function;

/**
 * Shows the network waiting dialog of a network game as a modal layer: the engine default dialog over the waiting state of the session's
 * barrier of the turns or confirmed inputs ({@link SessionStatus#getWaitingState()}), of an engine session or of a game's own network driver.
 * It is shown while the waiting state's countdown runs ({@link #isWaiting}).
 * <p>
 * The dialog shows the title ({@link HudText#WAITING_TITLE}), one row per overdue participant and the drop button
 * ({@link HudText#WAITING_DROP}), in the engine texts of the run's locale ({@link HudTexts}). A row shows the participant's name and its
 * seconds ({@link #getCountdownSeconds(LockstepPeer)}). The names come from the mod ({@link #setPeerNames}), by default
 * {@link HudText#WAITING_PLAYER} of the participant's player. The drop button is enabled while a person may drop an overdue participant
 * ({@link WaitingState#canRequestDrop}); its press drops those participants ({@link SessionStatus#dropWaitingPeers()}).
 * <p>
 * Its host puts it on the client's {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack} while it waits and lays it out around a point
 * at each frame ({@link #placeAt}): its size follows its rows.
 * <p>
 * The dialog draws in the theme's dialog box, padded by its padding ({@link HudStyles#DIALOG}, {@link HudStyles#DIALOG_PADDING}), the names in
 * the theme's {@link HudStyles#NAME_COLOR}. A row's seconds until a person may drop it are in {@link HudStyles#STAT_COLOR}, its seconds until
 * it is dropped by itself in {@link HudStyles#REFUSAL_COLOR}. The button is a toolkit {@link Button} in the theme's {@link HudStyles#BUTTON}
 * boxes.
 */
public final class WaitingDialog extends UiLayer {
    /**
     * The name of the dialog's layer.
     */
    public static final @NotNull String NAME = "waiting";
    /**
     * The seconds of a hidden dialog or of a row without seconds.
     */
    public static final int HIDDEN = -1;

    private static final float MINIMUM_WIDTH = 280;
    private static final float COUNTDOWN_GAP = 16;
    private static final float BUTTON_PADDING = 12;
    private static final float BUTTON_MARGIN = 6;
    private static final float MINIMUM_BUTTON_WIDTH = 96;
    private static final float HALF_DIVISOR = 2;
    private static final long MILLISECONDS_PER_SECOND = 1000L;

    private static int toSeconds(long countdownMillis) {
        return countdownMillis < 0L ? HIDDEN : (int) Math.ceilDiv(countdownMillis, MILLISECONDS_PER_SECOND);
    }


    private final @NotNull SessionStatus session;
    private final @NotNull Font font;
    private final @NotNull HudTexts texts;

    private final @NotNull Button dropButton;

    private final @NotNull StringBuilder countdownText;

    private @NotNull Function<@NotNull LockstepPeer, @NotNull String> peerNames;

    /**
     * Creates a {@link WaitingDialog} instance that names the participants by their players.
     *
     * @param session the status of the network session whose waiting state the dialog shows
     * @param font    the font of the dialog
     * @param texts   the engine texts of the run's locale
     * @param theme   the theme the dialog draws in
     */
    public WaitingDialog(@NotNull SessionStatus session, @NotNull Font font, @NotNull HudTexts texts, @NotNull Theme theme) {
        super(NAME, theme, true);

        this.session = session;
        this.font    = font;
        this.texts   = texts;

        this.dropButton = new Button(texts.get(HudText.WAITING_DROP));

        this.countdownText = new StringBuilder();

        this.peerNames = peer -> {
            Player player = session.getRoster().getPlayer(peer);

            return player != null ? texts.format(HudText.WAITING_PLAYER, player.getIndex() + 1) : texts.get(HudText.WAITING_OBSERVER);
        };

        this.dropButton.setStyleKey(HudStyles.BUTTON);
        this.dropButton.setTextAlignment(TextAlignment.CENTER);
        this.dropButton.setPressActivated(true);
        this.add(this.dropButton);
        this.getController().bind(this.dropButton).onActivated(button -> session.dropWaitingPeers());
    }

    /**
     * Sets the shown name of each participant, for example the names of the room's members.
     *
     * @param peerNames the name of each participant
     */
    public void setPeerNames(@NotNull Function<@NotNull LockstepPeer, @NotNull String> peerNames) {
        this.peerNames = peerNames;
    }

    /**
     * @return the drop button
     */
    public @NotNull Button getDropButton() {
        return this.dropButton;
    }


    /**
     * Returns the countdown of the waiting state ({@link WaitingState#getCountdownMillis()}) in whole seconds, rounded up.
     *
     * @return the seconds, or {@link #HIDDEN} while no countdown runs
     */
    public int getCountdownSeconds() {
        WaitingState waiting = this.session.getWaitingState();

        return toSeconds(waiting == null ? WaitingState.NO_COUNTDOWN : waiting.getCountdownMillis());
    }

    /**
     * Returns the seconds the row of an overdue participant shows: its drop request countdown while it runs
     * ({@link WaitingState#getDropRequestCountdownMillis}), else its drop countdown ({@link WaitingState#getDropCountdownMillis}), in whole
     * seconds, rounded up.
     *
     * @param peer an awaited participant
     * @return the seconds, or {@link #HIDDEN} while the row shows none
     */
    public int getCountdownSeconds(@NotNull LockstepPeer peer) {
        WaitingState waiting = this.session.getWaitingState();

        if (waiting == null) {
            return HIDDEN;
        }

        long dropRequestCountdown = waiting.getDropRequestCountdownMillis(peer);

        return toSeconds(dropRequestCountdown > 0L ? dropRequestCountdown : waiting.getDropCountdownMillis(peer));
    }

    /**
     * @return {@code true} while the waiting state's countdown runs and the dialog shows, {@code false} otherwise
     */
    public boolean isWaiting() {
        return this.getCountdownSeconds() != HIDDEN;
    }

    /**
     * Lays the dialog out centred on a point, as large as its rows need, and enables the drop button while a person may drop an overdue
     * participant; a dialog that does not wait gets no size.
     *
     * @param centerX the x of the point on the surface
     * @param centerY the y of the point on the surface
     */
    public void placeAt(float centerX, float centerY) {
        WaitingState waiting = this.session.getWaitingState();
        List<LockstepPeer> overdue = waiting != null && this.isWaiting() ? waiting.getOverduePeers() : List.of();

        if (waiting == null || overdue.isEmpty()) {
            this.setBounds(centerX, centerY, 0, 0);
            this.dropButton.setBounds(0, 0, 0, 0);
            this.dropButton.setEnabled(false);

            return;
        }

        String dropLabel = this.texts.get(HudText.WAITING_DROP);
        float padding = this.getTheme().getSize(HudStyles.DIALOG_PADDING);
        float contentWidth = this.font.measure(this.texts.get(HudText.WAITING_TITLE));
        boolean droppable = false;

        for (LockstepPeer peer : overdue) {
            float rowWidth = this.font.measure(this.peerNames.apply(peer)) + COUNTDOWN_GAP + this.font.measure(this.writeCountdown(peer));

            contentWidth = Math.max(contentWidth, rowWidth);
            droppable    = droppable || waiting.canRequestDrop(peer);
        }

        float width = Math.max(contentWidth + 2 * padding, MINIMUM_WIDTH);
        float buttonWidth = Math.max(this.font.measure(dropLabel) + 2 * BUTTON_PADDING, MINIMUM_BUTTON_WIDTH);
        float buttonHeight = this.font.getLineHeight() + 2 * BUTTON_MARGIN;
        float height = (1 + overdue.size()) * this.font.getLineHeight() + BUTTON_MARGIN + buttonHeight + 2 * padding;

        this.setBounds(centerX - width / HALF_DIVISOR, centerY - height / HALF_DIVISOR, width, height);
        this.dropButton.setText(dropLabel);
        this.dropButton.setBounds(width - padding - buttonWidth, height - padding - buttonHeight, buttonWidth, buttonHeight);
        this.dropButton.setEnabled(droppable);
    }

    /**
     * Checks whether a position of the surface lies on the drop button of the waiting dialog.
     *
     * @param x the x on the surface
     * @param y the y on the surface
     * @return {@code true} if the dialog waits and the position lies on the drop button, {@code false} otherwise
     */
    public boolean isDropButtonAt(float x, float y) {
        return this.isWaiting() && this.dropButton.isAt(x - this.getX(), y - this.getY());
    }

    /**
     * Draws the widget itself: the dialog box, the title and the overdue participants' rows; the drop button draws over it. Draws nothing while
     * the dialog does not wait.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        WaitingState waiting = this.session.getWaitingState();

        if (waiting == null || !this.isWaiting() || this.getWidth() <= 0) {
            return;
        }

        float padding = theme.getSize(HudStyles.DIALOG_PADDING);
        float left = x + padding;
        float right = x + this.getWidth() - padding;
        float lineHeight = this.font.getLineHeight();
        float lineY = y + padding;

        theme.get(HudStyles.DIALOG).draw(canvas, x, y, this.getWidth(), this.getHeight());
        this.font.draw(canvas, this.texts.get(HudText.WAITING_TITLE), left, lineY, theme.getColor(HudStyles.TEXT_COLOR));

        for (LockstepPeer peer : waiting.getOverduePeers()) {
            StringBuilder countdown = this.writeCountdown(peer);
            int countdownColor = theme.getColor(waiting.getDropRequestCountdownMillis(peer) > 0L ? HudStyles.STAT_COLOR : HudStyles.REFUSAL_COLOR);

            lineY += lineHeight;
            this.font.draw(canvas, this.peerNames.apply(peer), left, lineY, theme.getColor(HudStyles.NAME_COLOR));
            this.font.draw(canvas, countdown, right - this.font.measure(countdown), lineY, countdownColor);
        }
    }

    /**
     * Writes the seconds of a participant's row, nothing while it shows none.
     */
    private @NotNull StringBuilder writeCountdown(@NotNull LockstepPeer peer) {
        int seconds = this.getCountdownSeconds(peer);

        this.countdownText.setLength(0);

        return seconds == HIDDEN ? this.countdownText : this.countdownText.append(seconds);
    }
}
