package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps a unit in the center of a {@link Camera}: each {@link #update} centers the camera on the followed unit's position in a {@link GameView}.
 * The follow ends when the unit leaves the game ({@link Unit#isInGame()}).
 */
public class CameraFollow {
    private final @NotNull Camera camera;
    private final @NotNull GameView view;

    private @Nullable Unit target;

    /**
     * Creates a {@link CameraFollow} instance that follows no unit.
     *
     * @param camera the camera it moves
     * @param view   the view of the followed unit's position
     */
    public CameraFollow(@NotNull Camera camera, @NotNull GameView view) {
        this.camera = camera;
        this.view   = view;

        this.target = null;
    }

    /**
     * @return the followed unit, or {@code null} for none
     */
    public @Nullable Unit findTarget() {
        return this.target;
    }

    /**
     * Follows a unit from the next update on, or ends the follow.
     *
     * @param target the unit, or {@code null} to follow none
     */
    public void setTarget(@Nullable Unit target) {
        this.target = target;
    }


    /**
     * Centers the camera on the followed unit, or ends the follow once the unit left the game.
     */
    public void update() {
        Unit followed = this.target;

        if (followed == null) {
            return;
        }

        if (!followed.isInGame()) {
            this.target = null;

            return;
        }

        UnitView shown = this.view.getUnitView(followed);

        this.camera.centerOn(shown.getX(), shown.getY());
    }
}
