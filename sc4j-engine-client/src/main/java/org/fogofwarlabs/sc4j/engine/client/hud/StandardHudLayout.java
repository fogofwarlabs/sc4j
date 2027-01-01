package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Places the HUD in the engine's arrangement: the engine default {@link HudLayout}. The resource display runs along the top at
 * {@link #RESOURCE_BAR_HEIGHT}. The console runs along the bottom at {@link #getConsoleHeight}: its plate over the whole width and on it, apart by
 * {@link #SECTION_GAP}, the minimap at the left at the map's aspect ({@link MinimapDisplay#getMapAspect}), at least square and at most
 * {@link #MINIMAP_WIDTH_SHARE} of the console's inner width where that is wider than square, the command display at the right in a grid of
 * {@link #COMMAND_COLUMNS} by {@link #COMMAND_ROWS}, and between them the selection display and the queue region.
 * <p>
 * The queue region takes up to the theme's {@link HudStyles#QUEUE_PANEL_WIDTH}, at most half the room, while the widget of its queue display or
 * of the replay controls is visible ({@link #placeSelection}). The replay controls stand over the region, whose box backs them while it hosts no
 * queue display. The command display gets no room while the HUD does not command. The message display covers the free part of the world,
 * {@link #MESSAGE_MARGIN} in from its edges.
 * <p>
 * A HUD without resource display covers no top bar, and a HUD without console plate, minimap, selection display, command display, queue display
 * and replay controls covers no console. Inside a shown console an empty role takes its room all the same.
 */
public class StandardHudLayout implements HudLayout {
    /**
     * The height of the resource bar in logical units.
     */
    public static final int RESOURCE_BAR_HEIGHT = 24;
    /**
     * The height of the bottom console in logical units on a screen of at least {@code PANEL_HEIGHT / CONSOLE_HEIGHT_SHARE} logical rows.
     */
    public static final int PANEL_HEIGHT = 160;
    /**
     * The largest part of the screen's logical height the console takes.
     */
    public static final float CONSOLE_HEIGHT_SHARE = 0.3f;
    /**
     * The gap between the console's sections and between a section and the console's edge, in logical units.
     */
    public static final int SECTION_GAP = 6;
    /**
     * The largest share of the console's inner width the minimap takes.
     */
    public static final float MINIMAP_WIDTH_SHARE = 0.25f;
    /**
     * The number of button columns of the command card.
     */
    public static final int COMMAND_COLUMNS = 3;
    /**
     * The number of button rows of the command card.
     */
    public static final int COMMAND_ROWS = 3;
    /**
     * The width of the command card in logical units on a wide screen.
     */
    public static final float COMMAND_CARD_WIDTH = 300;
    /**
     * The room between the message display and the edges of the free part of the world, in logical units.
     */
    public static final float MESSAGE_MARGIN = 8;

    /**
     * The command card takes at most this part of the room right of the minimap.
     */
    private static final float COMMAND_CARD_SHARE = 3;
    /**
     * The gaps across the console with a command card: at both edges and between the minimap, the selection panel and the card.
     */
    private static final int GAPS_WITH_CARD = 4;
    /**
     * The gaps across the console without a command card: at both edges and between the minimap and the selection panel.
     */
    private static final int GAPS_WITHOUT_CARD = 3;

    /**
     * Returns the height of the bottom console on a screen: {@link #PANEL_HEIGHT}, at most {@link #CONSOLE_HEIGHT_SHARE} of the screen's
     * height, rounded to whole units.
     *
     * @param height the logical height of the screen
     * @return the console height in logical units
     */
    public static int getConsoleHeight(float height) {
        return Math.min(PANEL_HEIGHT, Math.round(height * CONSOLE_HEIGHT_SHARE));
    }

    /**
     * Places the selection display and the queue region of a HUD side by side in a rectangle. While the widget of the replay controls, or of the
     * queue display of a HUD without them, is visible the queue region takes the right part at the theme's
     * {@link HudStyles#QUEUE_PANEL_WIDTH}, at most half the room less the gap, and the selection display the rest left of the gap; else the
     * selection display takes the whole rectangle and the queue region is hidden. The replay controls are placed over the queue region.
     *
     * @param hud    the HUD layer
     * @param left   the left edge of the rectangle
     * @param top    the top edge of the rectangle
     * @param width  the width of the rectangle
     * @param height the height of the rectangle
     * @param gap    the room between the selection display and the queue region
     */
    public static void placeSelection(@NotNull HudLayer hud, float left, float top, float width, float height, float gap) {
        SelectionDisplay selection = hud.findSelectionDisplay();
        ReplayControls replay = hud.findReplayControls();
        HudPart regionPart = replay != null ? replay : hud.findQueueDisplay();
        Widget region = hud.getQueueRegion();
        Widget panel = regionPart != null ? regionPart.getWidget() : null;

        if (panel == null || !panel.isVisible()) {
            region.setBounds(left + width, top, 0, height);
            region.setVisible(false);

            if (selection != null) {
                selection.getWidget().setBounds(left, top, width, height);
            }

            if (panel != null) {
                panel.setBounds(replay != null ? region.getLeft() : 0, replay != null ? top : 0, 0, height);
            }

            return;
        }

        float queueWidth = Math.min(hud.getTheme().getSize(HudStyles.QUEUE_PANEL_WIDTH), Math.max(width - gap, 0) / 2);
        float selectionWidth = Math.max(width - gap - queueWidth, 0);

        region.setBounds(left + selectionWidth + gap, top, queueWidth, height);
        region.setVisible(true);
        panel.setBounds(replay != null ? region.getLeft() : 0, replay != null ? top : 0, queueWidth, height);

        if (selection != null) {
            selection.getWidget().setBounds(left, top, selectionWidth, height);
        }
    }


    /**
     * @return the number of button columns of the command display: {@link #COMMAND_COLUMNS}
     */
    @Override
    public int getCommandColumns() {
        return COMMAND_COLUMNS;
    }

    /**
     * @return the number of button rows of the command display: {@link #COMMAND_ROWS}
     */
    @Override
    public int getCommandRows() {
        return COMMAND_ROWS;
    }

    /**
     * Lays the HUD out on a screen.
     *
     * @param hud    the HUD layer, already as large as the screen
     * @param width  the logical width of the screen
     * @param height the logical height of the screen
     */
    @Override
    public void layOut(@NotNull HudLayer hud, float width, float height) {
        HudPart plate = hud.findConsolePlate();
        ResourceDisplay resources = hud.findResourceDisplay();
        MinimapDisplay minimap = hud.findMinimapDisplay();
        SelectionDisplay selection = hud.findSelectionDisplay();
        CommandDisplay commands = hud.findCommandDisplay();
        MessageDisplay messages = hud.findMessageDisplay();
        ReplayControls replay = hud.findReplayControls();
        HudPart regionPart = replay != null ? replay : hud.findQueueDisplay();

        boolean consoleShown = plate != null || minimap != null || selection != null || commands != null || regionPart != null;
        int barHeight = resources != null ? RESOURCE_BAR_HEIGHT : 0;
        int consoleHeight = consoleShown ? getConsoleHeight(height) : 0;
        float consoleTop = height - consoleHeight;
        float sectionTop = consoleTop + SECTION_GAP;
        float sectionHeight = Math.max(consoleHeight - 2 * SECTION_GAP, 0);
        float innerWidth = Math.max(width - 2 * SECTION_GAP, 0);

        float mapAspect = minimap != null ? minimap.getMapAspect() : 1;
        float minimapHeight = Math.min(sectionHeight, innerWidth);
        float minimapWidth = Math.min(Math.max(minimapHeight * mapAspect, minimapHeight), Math.max(innerWidth * MINIMAP_WIDTH_SHARE, minimapHeight));
        boolean commanding = hud.isCommanding();
        float cardWidth = commanding
                          ? Math.min(COMMAND_CARD_WIDTH, Math.max(width - minimapWidth - GAPS_WITH_CARD * SECTION_GAP, 0) / COMMAND_CARD_SHARE)
                          : 0;
        float room = Math.max(width - minimapWidth - cardWidth - (commanding ? GAPS_WITH_CARD : GAPS_WITHOUT_CARD) * SECTION_GAP, 0);

        hud.setViewInsets(0, barHeight, 0, consoleHeight);

        if (resources != null) {
            resources.getWidget().setBounds(0, 0, width, RESOURCE_BAR_HEIGHT);
        }

        if (plate != null) {
            plate.getWidget().setBounds(0, consoleTop, width, consoleHeight);
        }

        if (minimap != null) {
            minimap.getWidget().setBounds(SECTION_GAP, sectionTop, minimapWidth, minimapHeight);
        }

        if (commands != null) {
            commands.getWidget().setBounds(width - SECTION_GAP - cardWidth, sectionTop, cardWidth, commanding ? sectionHeight : 0);
        }

        if (messages != null) {
            messages.getWidget().setBounds(MESSAGE_MARGIN, barHeight + MESSAGE_MARGIN, Math.max(width - 2 * MESSAGE_MARGIN, 0),
                                           Math.max(consoleTop - barHeight - 2 * MESSAGE_MARGIN, 0));
        }

        placeSelection(hud, minimapWidth + 2 * SECTION_GAP, sectionTop, room, sectionHeight, SECTION_GAP);
    }
}
