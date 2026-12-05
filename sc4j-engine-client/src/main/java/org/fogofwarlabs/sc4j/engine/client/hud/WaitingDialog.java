package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingPeers;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Function;

/**
 * Shows the network waiting dialog of a network game as a modal layer: the engine default dialog over the waiting state of the session's
 * barrier of the turns or confirmed inputs ({@link NetworkSession#getWaitingPeers()}). It is shown while the barrier has overdue participants
 * ({@link #isWaiting}): the title ({@link HudText#WAITING_TITLE}) with the seconds until the first overdue participant is dropped
 * ({@link #getCountdownSeconds()}) at its right, the name of each overdue participant under it, and the drop button ({@link HudText#WAITING_DROP}),
 * whose press drops the overdue participants ({@link NetworkSession#dropWaitingPeers()}), in the engine texts of the run's locale
 * ({@link HudTexts}). The names come from the mod ({@link #setPeerNames}), by default {@link HudText#WAITING_PLAYER} of the participant's
 * player. Its host puts it on the client's {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack} while it waits and lays it
 * out around a point ({@link #placeAt}): its size follows its lines.
 * <p>
 * The dialog draws in the theme's dialog box, padded by its padding ({@link HudStyles#DIALOG}, {@link HudStyles#DIALOG_PADDING}), the names in
 * the theme's {@link HudStyles#NAME_COLOR}; its button is a toolkit {@link Button} in the theme's {@link HudStyles#BUTTON} boxes.
 */
public final class WaitingDialog extends UiLayer {
    /**
     * The name of the dialog's layer.
     */
    public static final @NotNull String NAME = "waiting";
    /**
     * The seconds of a hidden dialog.
     */
    public static final int HIDDEN = -1;

    private static final float MINIMUM_WIDTH = 280;
    private static final float COUNTDOWN_GAP = 16;
    private static final float BUTTON_PADDING = 12;
    private static final float BUTTON_MARGIN = 6;
    private static final float MINIMUM_BUTTON_WIDTH = 96;
    private static final float HALF_DIVISOR = 2;
    private static final long MILLISECONDS_PER_SECOND = 1000L;

    private final @NotNull NetworkSession session;
    private final @NotNull Font font;
    private final @NotNull HudTexts texts;

    private final @NotNull Button dropButton;

    private final @NotNull StringBuilder countdownText;

    private @NotNull Function<@NotNull LockstepPeer, @NotNull String> peerNames;

    /**
     * Creates a {@link WaitingDialog} instance that names the participants by their players.
     *
     * @param session the network session whose waiting state the dialog shows
     * @param font    the font of the dialog
     * @param texts   the engine texts of the run's locale
     * @param theme   the theme the dialog draws in
     */
    public WaitingDialog(@NotNull NetworkSession session, @NotNull Font font, @NotNull HudTexts texts, @NotNull Theme theme) {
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
     * Returns the seconds the dialog shows: the time from the waiting state's latest update until the first overdue participant is dropped,
     * rounded up to whole seconds.
     *
     * @return the seconds, or {@link #HIDDEN} while no participant is overdue
     */
    public int getCountdownSeconds() {
        WaitingPeers waiting = this.session.getWaitingPeers();
        long countdownMillis = waiting == null ? -1L : waiting.getCountdownMillis();

        return countdownMillis < 0L ? HIDDEN : (int) Math.ceilDiv(countdownMillis, MILLISECONDS_PER_SECOND);
    }

    /**
     * @return {@code true} while the session's barrier has overdue participants and the dialog shows, {@code false} otherwise
     */
    public boolean isWaiting() {
        return this.getCountdownSeconds() != HIDDEN;
    }

    /**
     * Lays the dialog out centred on a point, as large as its lines need; a dialog that does not wait gets no size.
     *
     * @param centerX the x of the point on the surface
     * @param centerY the y of the point on the surface
     */
    public void placeAt(float centerX, float centerY) {
        WaitingPeers waiting = this.session.getWaitingPeers();
        List<LockstepPeer> overdue = waiting != null && this.isWaiting() ? waiting.getOverduePeers() : List.of();

        if (overdue.isEmpty()) {
            this.setBounds(centerX, centerY, 0, 0);
            this.dropButton.setBounds(0, 0, 0, 0);

            return;
        }

        String dropLabel = this.texts.get(HudText.WAITING_DROP);
        float padding = this.getTheme().getSize(HudStyles.DIALOG_PADDING);
        float contentWidth = this.font.measure(this.texts.get(HudText.WAITING_TITLE)) + COUNTDOWN_GAP + this.font.measure(this.writeCountdown());

        for (LockstepPeer peer : overdue) {
            contentWidth = Math.max(contentWidth, this.font.measure(this.peerNames.apply(peer)));
        }

        float width = Math.max(contentWidth + 2 * padding, MINIMUM_WIDTH);
        float buttonWidth = Math.max(this.font.measure(dropLabel) + 2 * BUTTON_PADDING, MINIMUM_BUTTON_WIDTH);
        float buttonHeight = this.font.getLineHeight() + 2 * BUTTON_MARGIN;
        float height = (1 + overdue.size()) * this.font.getLineHeight() + BUTTON_MARGIN + buttonHeight + 2 * padding;

        this.setBounds(centerX - width / HALF_DIVISOR, centerY - height / HALF_DIVISOR, width, height);
        this.dropButton.setText(dropLabel);
        this.dropButton.setBounds(width - padding - buttonWidth, height - padding - buttonHeight, buttonWidth, buttonHeight);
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
     * Draws the widget itself: the dialog box, the title with the countdown and the overdue participants' names; the drop button draws over it.
     * Draws nothing while the dialog does not wait.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        WaitingPeers waiting = this.session.getWaitingPeers();

        if (waiting == null || !this.isWaiting() || this.getWidth() <= 0) {
            return;
        }

        float padding = theme.getSize(HudStyles.DIALOG_PADDING);
        float left = x + padding;
        float lineHeight = this.font.getLineHeight();
        float lineY = y + padding;
        StringBuilder countdown = this.writeCountdown();

        theme.get(HudStyles.DIALOG).draw(canvas, x, y, this.getWidth(), this.getHeight());
        this.font.draw(canvas, this.texts.get(HudText.WAITING_TITLE), left, lineY, theme.getColor(HudStyles.TEXT_COLOR));
        this.font.draw(canvas, countdown, x + this.getWidth() - padding - this.font.measure(countdown), lineY,
                       theme.getColor(HudStyles.REFUSAL_COLOR));

        for (LockstepPeer peer : waiting.getOverduePeers()) {
            lineY += lineHeight;
            this.font.draw(canvas, this.peerNames.apply(peer), left, lineY, theme.getColor(HudStyles.NAME_COLOR));
        }
    }

    private @NotNull StringBuilder writeCountdown() {
        this.countdownText.setLength(0);

        return this.countdownText.append(Math.max(this.getCountdownSeconds(), 0));
    }
}
