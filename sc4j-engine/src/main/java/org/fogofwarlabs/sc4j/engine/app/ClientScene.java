package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.Scene;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Defines one screen of an engine-only mod's client: a {@link Scene} that opens with the {@link SceneClient} it runs on and draws on its
 * {@link Canvas}, between the canvas's {@link Canvas#begin} and {@link Canvas#end}.
 * <p>
 * A scene of a fixed size, for example a dialog, states the logical area it needs ({@link #getMinimumWidth}, {@link #getMinimumHeight}); the
 * client draws every frame in a logical area of at least the largest need of its scenes and the engine minimum
 * ({@link UiSurface#MINIMUM_WIDTH} by {@link UiSurface#MINIMUM_HEIGHT}), at a lower display scale where the window is smaller
 * ({@link UiSurface#fitTo}).
 * <p>
 * A scene that renders with render passes of its own, for example a world renderer, gives a {@link FrameRenderer}
 * ({@link #findFrameRenderer}): it renders into the window's frame before the canvas drawing, and the client draws no background under it. A
 * scene states whether it shows a menu or a game ({@link #getFrameContext}), which chooses the frame limit of the client's main loop. A scene
 * with an edit control that has the focus takes text ({@link #isTakingText}): the client then enables the window's input method and hands the
 * scene its composition events.
 */
public interface ClientScene extends Scene<SceneClient, Canvas> {
    /**
     * Returns the logical width the scene needs to show whole. The default is {@code 0}: the scene lays itself out at any width from the
     * engine minimum.
     *
     * @return the logical width the scene needs
     */
    default int getMinimumWidth() {
        return 0;
    }

    /**
     * Returns the logical height the scene needs to show whole. The default is {@code 0}: the scene lays itself out at any height from the
     * engine minimum.
     *
     * @return the logical height the scene needs
     */
    default int getMinimumHeight() {
        return 0;
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current. The default is
     * {@link FrameContext#MENU}.
     *
     * @return the frame context of the scene
     */
    default @NotNull FrameContext getFrameContext() {
        return FrameContext.MENU;
    }

    /**
     * Finds the renderer of the scene's own render passes, which renders each frame into the window's target before the canvas drawing. The
     * default is none: the client draws a black background and then the scene on the canvas.
     *
     * @return the renderer, or {@code null} if the scene draws only on the canvas
     */
    default @Nullable FrameRenderer findFrameRenderer() {
        return null;
    }

    /**
     * Returns whether an edit control of the scene has the focus, for example a focused text input of its layer
     * ({@link UiLayer#isTakingText}): while it does, the client enables the window's input method and
     * hands the scene the composition events ({@link InputEvent#isCompositionEvent}). The default is
     * {@code false}: keys reach the scene as plain keys and typed characters.
     *
     * @return {@code true} if the scene takes composed text, {@code false} otherwise
     */
    default boolean isTakingText() {
        return false;
    }

    /**
     * Called when the user closes the window or something asks it to close ({@link HostWindow#requestClose}). The default lets the client end.
     * A scene that returns {@code true} asks the player itself and then ends the client with {@link SceneClient#requestQuit}; the client keeps
     * running until then, and each new request comes here again.
     *
     * @return {@code true} to keep the client open, {@code false} to let it end
     */
    default boolean handleCloseRequest() {
        return false;
    }
}
