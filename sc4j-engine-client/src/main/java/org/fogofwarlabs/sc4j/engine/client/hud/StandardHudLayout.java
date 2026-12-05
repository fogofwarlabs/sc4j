package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Places the HUD in the engine's arrangement: the engine default {@link HudLayout}, which places whatever parts fill the HUD's roles. The resource
 * display runs along the top at {@link #RESOURCE_BAR_HEIGHT}; the console runs along the bottom: its plate over the whole width at
 * {@link #PANEL_HEIGHT}, or at {@link #CONSOLE_HEIGHT_SHARE} of a lower screen ({@link #getConsoleHeight}), and on it, in sections apart by
 * {@link #SECTION_GAP}, the minimap at the left (as high as the console's inside and as wide as the map's aspect asks
 * ({@link MinimapDisplay#getMapAspect}), at most {@link #MINIMAP_WIDTH_SHARE} of the width, so the map shows undistorted), the command display at
 * the right in a grid of {@link #COMMAND_COLUMNS} by {@link #COMMAND_ROWS} (at most {@link #COMMAND_CARD_WIDTH} wide and a third of the room
 * right of the minimap; no room while the HUD does not command, a replay), and between them the selection display and the queue region, which
 * takes up to the theme's {@link HudStyles#QUEUE_PANEL_WIDTH} (at most half the room) while its part's widget is visible, else the selection
 * display takes the whole room. The world shows free between the resource display and the console; the message display covers that free part,
 * {@link #MESSAGE_MARGIN} in from its edges. An empty role takes its room all the same.
 */
public final class StandardHudLayout implements HudLayout {
    /**
     * The height of the resource bar in logical units.
     */
    public static final int RESOURCE_BAR_HEIGHT = 24;
    /**
     * The height of the bottom console in logical units on a screen of at least {@code PANEL_HEIGHT / CONSOLE_HEIGHT_SHARE} logical rows.
     */
    public static final int PANEL_HEIGHT = 160;
    /**
     * The largest part of the screen's logical height the console takes, so that the world view keeps the rest on a low screen.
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
        int consoleHeight = getConsoleHeight(height);
        float consoleTop = height - consoleHeight;
        float sectionTop = consoleTop + SECTION_GAP;
        float sectionHeight = consoleHeight - 2 * SECTION_GAP;
        float innerWidth = Math.max(width - 2 * SECTION_GAP, 0);

        HudPart plate = hud.getConsolePlate();
        ResourceDisplay resources = hud.getResourceDisplay();
        MinimapDisplay minimap = hud.getMinimapDisplay();
        SelectionDisplay selection = hud.getSelectionDisplay();
        CommandDisplay commands = hud.getCommandDisplay();
        MessageDisplay messages = hud.getMessageDisplay();
        HudPart regionPart = hud.findQueueRegionPart();

        float mapAspect = minimap != null ? minimap.getMapAspect() : 1;
        float minimapHeight = Math.min(sectionHeight, innerWidth);
        float minimapWidth = Math.min(Math.max(minimapHeight * mapAspect, minimapHeight), Math.max(innerWidth * MINIMAP_WIDTH_SHARE, minimapHeight));
        boolean commanding = hud.isCommanding();
        float cardWidth = commanding
                          ? Math.min(COMMAND_CARD_WIDTH, Math.max(width - minimapWidth - GAPS_WITH_CARD * SECTION_GAP, 0) / COMMAND_CARD_SHARE)
                          : 0;
        float room = Math.max(width - minimapWidth - cardWidth - (commanding ? GAPS_WITH_CARD : GAPS_WITHOUT_CARD) * SECTION_GAP, 0);
        float selectionLeft = minimapWidth + 2 * SECTION_GAP;
        Widget region = hud.getQueueRegion();
        Widget panel = regionPart != null ? regionPart.getWidget() : null;

        hud.setViewInsets(0, RESOURCE_BAR_HEIGHT, 0, consoleHeight);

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
            messages.getWidget().setBounds(MESSAGE_MARGIN, RESOURCE_BAR_HEIGHT + MESSAGE_MARGIN,
                                           Math.max(width - 2 * MESSAGE_MARGIN, 0),
                                           Math.max(consoleTop - RESOURCE_BAR_HEIGHT - 2 * MESSAGE_MARGIN, 0));
        }

        if (panel == null || !panel.isVisible()) {
            region.setBounds(selectionLeft + room, sectionTop, 0, sectionHeight);
            region.setVisible(false);

            if (selection != null) {
                selection.getWidget().setBounds(selectionLeft, sectionTop, room, sectionHeight);
            }

            if (panel != null) {
                panel.setBounds(0, 0, 0, sectionHeight);
            }

            return;
        }

        float queueWidth = Math.min(hud.getTheme().getSize(HudStyles.QUEUE_PANEL_WIDTH), Math.max(room - SECTION_GAP, 0) / 2);
        float selectionWidth = Math.max(room - SECTION_GAP - queueWidth, 0);

        region.setBounds(selectionLeft + selectionWidth + SECTION_GAP, sectionTop, queueWidth, sectionHeight);
        region.setVisible(true);
        panel.setBounds(0, 0, queueWidth, sectionHeight);

        if (selection != null) {
            selection.getWidget().setBounds(selectionLeft, sectionTop, selectionWidth, sectionHeight);
        }
    }
}
