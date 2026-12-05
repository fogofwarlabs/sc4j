package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.camera.CameraDriver;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.MinimapDisplay;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementLayer;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the cursor context of a game screen's pointer, the engine default {@link CursorResolver}: the scroll direction of the camera driver's edge
 * (not during a selection drag); over the HUD's minimap, the target cursor while an action waits, else the normal one; over the other HUD widgets the
 * normal one; while a building waits for its site, whether the game's placement rules take the pointed site; while another action waits, the target
 * cursor; else the hovered unit the local player sees, as friend (the player or an ally by the game's relations), enemy or neutral (a neutral
 * controller), or the normal cursor. A screen without pointer position or without local player (a replay) hovers nothing.
 */
public final class StandardCursorResolver implements CursorResolver {
    private final @NotNull GameView view;

    private final @NotNull ScreenPointer pointer;
    private final @NotNull CameraDriver cameraDriver;
    private final @NotNull ScreenSelection selection;
    private final @NotNull HudLayer hud;
    private final @NotNull PlacementLayer placement;
    private final @NotNull CommandIssuer issuer;

    /**
     * Creates a {@link StandardCursorResolver} instance.
     *
     * @param view         the game view
     * @param pointer      the screen's pointer, whose position the cursor context follows
     * @param cameraDriver the camera driver, whose scroll edge gives the scroll cursors
     * @param selection    the selection, whose drag hides the scroll cursors and whose picker finds the unit under the pointer
     * @param hud          the HUD layer
     * @param placement    the placement layer
     * @param issuer       the issuer, whose pending action asks for the target cursor
     */
    public StandardCursorResolver(@NotNull GameView view, @NotNull ScreenPointer pointer, @NotNull CameraDriver cameraDriver,
                                  @NotNull ScreenSelection selection, @NotNull HudLayer hud, @NotNull PlacementLayer placement,
                                  @NotNull CommandIssuer issuer) {
        this.view = view;

        this.pointer      = pointer;
        this.cameraDriver = cameraDriver;
        this.selection    = selection;
        this.hud          = hud;
        this.placement    = placement;
        this.issuer       = issuer;
    }

    /**
     * Finds the cursor context of the pointer.
     *
     * @return the cursor context
     */
    @Override
    public @NotNull CursorContext findContext() {
        float x = this.pointer.getPointerX();
        float y = this.pointer.getPointerY();
        CommandAction pending = this.issuer.getPendingAction();
        MinimapDisplay minimap = this.hud.getMinimapDisplay();

        if (x < 0) {
            return CursorContext.NORMAL;
        }

        if (!this.selection.getDrag().isDragging()) {
            CursorContext scrolling = CursorContext.ofScroll(this.cameraDriver.getScrollEdgeX(), this.cameraDriver.getScrollEdgeY());

            if (scrolling != null) {
                return scrolling;
            }
        }

        if (minimap != null && minimap.getWidget().isAt(x, y)) {
            return pending != null ? CursorContext.TARGET : CursorContext.NORMAL;
        }

        if (this.isOverHud(x, y)) {
            return CursorContext.NORMAL;
        }

        if (this.placement.isShown()) {
            this.placement.moveTo(x, y);

            return this.placement.isBuildable() ? CursorContext.PLACE : CursorContext.PLACE_INVALID;
        }

        if (pending != null) {
            return CursorContext.TARGET;
        }

        CommandTarget hovered = this.selection.getPicker().pick(x, y);

        return this.findHoverContext(hovered != null ? hovered.getUnit() : null);
    }

    /**
     * Checks whether a position of the screen is over the HUD: whether a HUD widget takes it, a {@link HudArea} by its hit shape.
     *
     * @param x the logical column
     * @param y the logical row
     * @return {@code true} if a HUD widget takes the position, {@code false} otherwise
     */
    public boolean isOverHud(float x, float y) {
        return this.hud.findSolidAt(x, y) != null || this.hud.findWidgetAt(x, y) != null;
    }

    private @NotNull CursorContext findHoverContext(@Nullable Unit unit) {
        Player player = this.view.getLocalPlayer();
        Player owner = unit != null ? this.view.getUnitView(unit).getOwner() : null;

        if (player == null || owner == null) {
            return CursorContext.NORMAL;
        }

        if (this.view.getPlayerView(owner).getControllerKind() == ControllerKind.NEUTRAL) {
            return CursorContext.HOVER_NEUTRAL;
        }

        boolean friend = owner == player || this.view.getRelations().isAlly(player, owner);

        return friend ? CursorContext.HOVER_FRIEND : CursorContext.HOVER_ENEMY;
    }
}
