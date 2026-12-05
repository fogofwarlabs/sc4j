package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.ui.Panel;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the HUD of a game screen as one {@link UiLayer} with one part per role ({@link HudPart}), whose widgets it draws and routes in this order:
 * the console plate, the {@link ResourceDisplay}, the {@link MinimapDisplay}, the {@link SelectionDisplay}, a queue region that hosts the
 * {@link ReplayControls}, else the {@link QueueDisplay}, the {@link CommandDisplay} and the {@link MessageDisplay}. A role may stay empty. The engine
 * widgets are the default parts ({@link ConsolePlate}, {@link ResourceBar}, {@link Minimap}, {@link SelectionPanel}, {@link ProductionQueuePanel},
 * {@link ReplayPanel}, {@link CommandCard}, {@link MessagePanel}); a game fills a role with a part of its own ({@link #setMinimapDisplay} and the
 * other setters) or extends this class for a HUD of its own. A {@link HudLayout} places whatever fills the roles ({@link #layOut}), by default the
 * {@link StandardHudLayout}, and sets the edges of the screen the HUD covers for the world, its view insets ({@link #setViewInsets}; none by
 * default). The parts' looks come from the layer's theme, the engine parts' texts from the layer's {@link HudTexts} of the run's locale
 * ({@link #getTexts}).
 * <p>
 * The HUD owns its parts: a part a setter replaces leaves the layer and is closed, and {@link #close} cancels the press a part holds and closes
 * every part it holds.
 */
public class HudLayer extends UiLayer {
    /**
     * The name of the HUD layer.
     */
    public static final @NotNull String NAME = "hud";

    private static final int CONSOLE_PLATE_ORDER = 0;
    private static final int RESOURCE_DISPLAY_ORDER = 1;
    private static final int MINIMAP_DISPLAY_ORDER = 2;
    private static final int SELECTION_DISPLAY_ORDER = 3;
    private static final int QUEUE_REGION_ORDER = 4;
    private static final int COMMAND_DISPLAY_ORDER = 5;
    private static final int MESSAGE_DISPLAY_ORDER = 6;

    private static void closePart(@Nullable HudPart part) {
        if (part != null) {
            part.close();
        }
    }


    private final @NotNull HudTexts texts;

    private final @NotNull Panel queueRegion;

    private @Nullable HudPart consolePlate;
    private @Nullable ResourceDisplay resourceDisplay;
    private @Nullable MinimapDisplay minimapDisplay;
    private @Nullable SelectionDisplay selectionDisplay;
    private @Nullable QueueDisplay queueDisplay;
    private @Nullable ReplayControls replayControls;
    private @Nullable CommandDisplay commandDisplay;
    private @Nullable MessageDisplay messageDisplay;

    private @NotNull HudLayout hudLayout;
    private boolean commanding;

    private float insetLeft;
    private float insetTop;
    private float insetRight;
    private float insetBottom;

    /**
     * Creates a {@link HudLayer} instance without parts, with the {@link StandardHudLayout}, an empty queue region and a command display that
     * takes room.
     *
     * @param theme the theme of the HUD
     * @param texts the engine texts of the run's locale, which the engine parts show
     */
    // The layer adds its queue region, a widget of its own, before a subclass constructs.
    @SuppressWarnings("this-escape")
    public HudLayer(@NotNull Theme theme, @NotNull HudTexts texts) {
        super(NAME, theme, false);

        this.texts = texts;

        this.queueRegion = new Panel();

        this.consolePlate     = null;
        this.resourceDisplay  = null;
        this.minimapDisplay   = null;
        this.selectionDisplay = null;
        this.queueDisplay     = null;
        this.replayControls   = null;
        this.commandDisplay   = null;
        this.messageDisplay   = null;

        this.hudLayout  = new StandardHudLayout();
        this.commanding = true;

        this.insetLeft   = 0;
        this.insetTop    = 0;
        this.insetRight  = 0;
        this.insetBottom = 0;

        this.queueRegion.setStyleKey(HudStyles.QUEUE_PANEL);
        this.queueRegion.setVisible(false);
        this.add(this.queueRegion);
    }

    /**
     * @return the engine texts of the run's locale, for example for a part the game adds
     */
    public final @NotNull HudTexts getTexts() {
        return this.texts;
    }

    /**
     * @return the plate of the bottom console, or {@code null} for none
     */
    public final @Nullable HudPart getConsolePlate() {
        return this.consolePlate;
    }

    /**
     * Sets the plate of the bottom console, drawn under the other parts; the replaced plate leaves the HUD and is closed.
     *
     * @param consolePlate the plate, or {@code null} for none
     */
    public final void setConsolePlate(@Nullable HudPart consolePlate) {
        HudPart previous = this.consolePlate;

        this.consolePlate = consolePlate;
        this.replacePart(previous, consolePlate, CONSOLE_PLATE_ORDER);
    }

    /**
     * @return the resource display, or {@code null} for none
     */
    public final @Nullable ResourceDisplay getResourceDisplay() {
        return this.resourceDisplay;
    }

    /**
     * Sets the resource display; the replaced display leaves the HUD and is closed.
     *
     * @param resourceDisplay the display, or {@code null} for none
     */
    public final void setResourceDisplay(@Nullable ResourceDisplay resourceDisplay) {
        ResourceDisplay previous = this.resourceDisplay;

        this.resourceDisplay = resourceDisplay;
        this.replacePart(previous, resourceDisplay, RESOURCE_DISPLAY_ORDER);
    }

    /**
     * @return the minimap display, or {@code null} for none
     */
    public final @Nullable MinimapDisplay getMinimapDisplay() {
        return this.minimapDisplay;
    }

    /**
     * Sets the minimap display; the replaced display leaves the HUD and is closed.
     *
     * @param minimapDisplay the display, or {@code null} for none
     */
    public final void setMinimapDisplay(@Nullable MinimapDisplay minimapDisplay) {
        MinimapDisplay previous = this.minimapDisplay;

        this.minimapDisplay = minimapDisplay;
        this.replacePart(previous, minimapDisplay, MINIMAP_DISPLAY_ORDER);
    }

    /**
     * @return the selection display, or {@code null} for none
     */
    public final @Nullable SelectionDisplay getSelectionDisplay() {
        return this.selectionDisplay;
    }

    /**
     * Sets the selection display; the replaced display leaves the HUD and is closed.
     *
     * @param selectionDisplay the display, or {@code null} for none
     */
    public final void setSelectionDisplay(@Nullable SelectionDisplay selectionDisplay) {
        SelectionDisplay previous = this.selectionDisplay;

        this.selectionDisplay = selectionDisplay;
        this.replacePart(previous, selectionDisplay, SELECTION_DISPLAY_ORDER);
    }

    /**
     * @return the region that hosts the replay controls or the queue display, in the theme's {@link HudStyles#QUEUE_PANEL} box while it has room
     */
    public final @NotNull Panel getQueueRegion() {
        return this.queueRegion;
    }

    /**
     * @return the production queue display, or {@code null} for none
     */
    public final @Nullable QueueDisplay getQueueDisplay() {
        return this.queueDisplay;
    }

    /**
     * Sets the production queue display, hosted in the queue region while the HUD has no replay controls; the layout gives the region its room
     * while the display's widget is visible ({@link Widget#isVisible}), as wide as the theme's {@link HudStyles#QUEUE_PANEL_WIDTH} at most. The
     * replaced display leaves the HUD and is closed.
     *
     * @param queueDisplay the display, or {@code null} for none
     */
    public final void setQueueDisplay(@Nullable QueueDisplay queueDisplay) {
        QueueDisplay previous = this.queueDisplay;

        if (previous == queueDisplay) {
            return;
        }

        this.queueDisplay = queueDisplay;
        this.hostRegionPart();
        closePart(previous);
    }

    /**
     * @return the replay controls, or {@code null} for none
     */
    public final @Nullable ReplayControls getReplayControls() {
        return this.replayControls;
    }

    /**
     * Sets the replay controls, hosted in the queue region in place of the queue display; the replaced controls leave the HUD and are closed.
     *
     * @param replayControls the controls, or {@code null} for none
     */
    public final void setReplayControls(@Nullable ReplayControls replayControls) {
        ReplayControls previous = this.replayControls;

        if (previous == replayControls) {
            return;
        }

        this.replayControls = replayControls;
        this.hostRegionPart();
        closePart(previous);
    }

    /**
     * @return the part the queue region hosts: the replay controls, else the queue display, or {@code null} for none
     */
    public final @Nullable HudPart findQueueRegionPart() {
        return this.replayControls != null ? this.replayControls : this.queueDisplay;
    }

    /**
     * @return the command display, or {@code null} for none
     */
    public final @Nullable CommandDisplay getCommandDisplay() {
        return this.commandDisplay;
    }

    /**
     * Sets the command display and gives it the layout's grid; the replaced display leaves the HUD and is closed.
     *
     * @param commandDisplay the display, or {@code null} for none
     */
    public final void setCommandDisplay(@Nullable CommandDisplay commandDisplay) {
        CommandDisplay previous = this.commandDisplay;

        this.commandDisplay = commandDisplay;
        this.replacePart(previous, commandDisplay, COMMAND_DISPLAY_ORDER);

        if (commandDisplay != null) {
            commandDisplay.setGrid(this.hudLayout.getCommandColumns(), this.hudLayout.getCommandRows());
        }
    }

    /**
     * @return the display of the message lines and the status line, or {@code null} for none
     */
    public final @Nullable MessageDisplay getMessageDisplay() {
        return this.messageDisplay;
    }

    /**
     * Sets the display of the message lines and the status line, drawn over the other parts; the replaced display leaves the HUD and is closed.
     *
     * @param messageDisplay the display, or {@code null} for none
     */
    public final void setMessageDisplay(@Nullable MessageDisplay messageDisplay) {
        MessageDisplay previous = this.messageDisplay;

        this.messageDisplay = messageDisplay;
        this.replacePart(previous, messageDisplay, MESSAGE_DISPLAY_ORDER);
    }

    /**
     * @return the layout that places the parts
     */
    public final @NotNull HudLayout getHudLayout() {
        return this.hudLayout;
    }

    /**
     * Sets the layout that places the parts from the next {@link #layOut} on, and gives the command display the layout's grid at once.
     *
     * @param hudLayout the layout
     */
    public final void setHudLayout(@NotNull HudLayout hudLayout) {
        CommandDisplay commands = this.commandDisplay;

        this.hudLayout = hudLayout;

        if (commands != null) {
            commands.setGrid(hudLayout.getCommandColumns(), hudLayout.getCommandRows());
        }
    }

    /**
     * @return {@code true} if the command display takes room (a session with a local player), {@code false} otherwise (a replay or an observer)
     */
    public final boolean isCommanding() {
        return this.commanding;
    }

    /**
     * Sets whether the command display takes room: a session without local player issues nothing.
     *
     * @param commanding whether the command display takes room
     */
    public final void setCommanding(boolean commanding) {
        this.commanding = commanding;
    }

    /**
     * @return the covered logical columns at the left edge of the screen, from the last layout
     */
    public final float getViewInsetLeft() {
        return this.insetLeft;
    }

    /**
     * @return the covered logical rows at the top edge of the screen, from the last layout
     */
    public final float getViewInsetTop() {
        return this.insetTop;
    }

    /**
     * @return the covered logical columns at the right edge of the screen, from the last layout
     */
    public final float getViewInsetRight() {
        return this.insetRight;
    }

    /**
     * @return the covered logical rows at the bottom edge of the screen, from the last layout
     */
    public final float getViewInsetBottom() {
        return this.insetBottom;
    }

    /**
     * Sets the edges of the screen the HUD covers for the world: the layout calls it; the game screen gives them the camera as its view insets
     * ({@link org.fogofwarlabs.sc4j.engine.client.camera.Camera#setViewInsets}), and the minimap outlines the camera's free part. Until a
     * layout sets them the HUD covers nothing, so the world has the whole screen.
     *
     * @param left   the covered logical columns at the left edge
     * @param top    the covered logical rows at the top edge
     * @param right  the covered logical columns at the right edge
     * @param bottom the covered logical rows at the bottom edge
     * @throws IllegalArgumentException if an inset is negative or not finite
     */
    public final void setViewInsets(float left, float top, float right, float bottom) {
        if (!(left >= 0) || !(top >= 0) || !(right >= 0) || !(bottom >= 0) || Float.isInfinite(left + top + right + bottom)) {
            throw Exceptions.newIllegalArgumentException("Invalid view insets {0}, {1}, {2}, {3}", left, top, right, bottom);
        }

        this.insetLeft   = left;
        this.insetTop    = top;
        this.insetRight  = right;
        this.insetBottom = bottom;
    }


    /**
     * Lays the HUD out on a screen: makes the layer as large as the screen, clears the view insets (the whole screen free for the world) and lets
     * the layout place the parts and set the edges it covers ({@link #setViewInsets}). An override that does not set the insets keeps those it
     * set last, none by default.
     *
     * @param width  the logical width of the screen
     * @param height the logical height of the screen
     */
    public void layOut(float width, float height) {
        this.setBounds(0, 0, width, height);
        this.setViewInsets(0, 0, 0, 0);
        this.hudLayout.layOut(this, width, height);
    }

    /**
     * Puts a part's widget in the place of the replaced part's: after the widgets of the parts of earlier roles, then closes the replaced part.
     */
    private void replacePart(@Nullable HudPart previous, @Nullable HudPart part, int order) {
        if (previous == part) {
            return;
        }

        if (previous != null) {
            this.remove(previous.getWidget());
        }

        if (part != null) {
            this.add(this.findPartIndex(order), part.getWidget());
        }

        closePart(previous);
    }

    /**
     * Finds the drawing position of the widget of a role: right after the widget of the nearest earlier role the HUD holds, else the bottom.
     */
    private int findPartIndex(int order) {
        int index = 0;

        for (int earlier = 0; earlier < order; earlier++) {
            Widget widget = this.findRoleWidget(earlier);

            if (widget != null && widget.getParent() == this) {
                index = this.getChildren().indexOf(widget) + 1;
            }
        }

        return index;
    }

    private @Nullable Widget findRoleWidget(int order) {
        if (order == QUEUE_REGION_ORDER) {
            return this.queueRegion;
        }

        HudPart part = switch (order) {
            case CONSOLE_PLATE_ORDER -> this.consolePlate;
            case RESOURCE_DISPLAY_ORDER -> this.resourceDisplay;
            case MINIMAP_DISPLAY_ORDER -> this.minimapDisplay;
            case SELECTION_DISPLAY_ORDER -> this.selectionDisplay;
            case COMMAND_DISPLAY_ORDER -> this.commandDisplay;
            case MESSAGE_DISPLAY_ORDER -> this.messageDisplay;
            default -> null;
        };

        return part != null ? part.getWidget() : null;
    }

    /**
     * Hosts the part the queue region shows ({@link #findQueueRegionPart}) as the region's only widget.
     */
    private void hostRegionPart() {
        HudPart shown = this.findQueueRegionPart();
        Widget hosted = this.queueRegion.getChildren().isEmpty() ? null : this.queueRegion.getChildren().getFirst();
        Widget shownWidget = shown != null ? shown.getWidget() : null;

        if (hosted == shownWidget) {
            return;
        }

        this.queueRegion.removeAll();

        if (shownWidget != null) {
            this.queueRegion.add(shownWidget);
        }
    }

    /**
     * Disposes resources.
     * <p>
     * Cancels the press a part holds ({@link #cancelPress}), then closes every part the HUD holds.
     */
    public void close() {
        IgnoreException.execute(
                this::cancelPress,
                () -> closePart(this.messageDisplay),
                () -> closePart(this.commandDisplay),
                () -> closePart(this.replayControls),
                () -> closePart(this.queueDisplay),
                () -> closePart(this.selectionDisplay),
                () -> closePart(this.minimapDisplay),
                () -> closePart(this.resourceDisplay),
                () -> closePart(this.consolePlate)
        );
    }
}
